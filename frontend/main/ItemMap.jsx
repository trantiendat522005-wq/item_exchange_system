import React, { useEffect, useRef, useState } from "react";
import L from "leaflet";
import "leaflet/dist/leaflet.css";
import {
  assetUrl,
  conditionLabel,
  escapeHtml,
  formatMoney,
  itemEmoji,
  pageUrl,
  tradeLabel,
} from "./app.js";
import {
  DEFAULT_MAP_CENTER,
  DEFAULT_MAP_ZOOM,
  formatShortPrice,
  resolveItemCoords,
} from "./mapData.js";

function createItemPinIcon(item, selected) {
  const rawImg = item?.imageUrl || item?.image_url || item?.thumbnailUrl || "";
  const imgUrl = assetUrl(rawImg);
  const thumbHtml = imgUrl
    ? `<img src="${escapeHtml(imgUrl)}" alt="" onerror="this.style.display='none';this.nextElementSibling.style.display='grid'" /><span class="pin-emoji" style="display:none">${itemEmoji(item)}</span>`
    : `<span class="pin-emoji">${itemEmoji(item)}</span>`;

  return L.divIcon({
    className: "tradehub-div-icon",
    html: `
      <div class="map-pin${selected ? " selected" : ""}">
        <div class="map-pin-thumb">${thumbHtml}</div>
        <span class="map-pin-price">${escapeHtml(formatShortPrice(item.estimatedValue))}</span>
      </div>
    `,
    iconSize: [86, 42],
    iconAnchor: [43, 42],
  });
}

function getPositionAsync(options) {
  return new Promise(function (resolve, reject) {
    navigator.geolocation.getCurrentPosition(resolve, reject, options);
  });
}

async function checkAndGetLocation() {
  if (!navigator.geolocation) {
    throw { reason: "UNSUPPORTED" };
  }

  let permState = "unknown";

  // Bước 1: Kiểm tra quyền trình duyệt trước
  if (navigator.permissions && navigator.permissions.query) {
    try {
      const status = await navigator.permissions.query({
        name: "geolocation",
      });
      permState = status.state; // "granted" | "prompt" | "denied"
      if (permState === "denied") {
        throw { reason: "BROWSER_DENIED" };
      }
    } catch (permErr) {
      if (permErr && permErr.reason === "BROWSER_DENIED") {
        throw permErr;
      }
    }
  }

  // Bước 2: Thử lấy tọa độ thực tế (GPS trước) để kiểm tra dịch vụ định vị có đang bật không
  try {
    return await getPositionAsync({
      enableHighAccuracy: true,
      timeout: 5000,
      maximumAge: 60000,
    });
  } catch (firstErr) {
    if (firstErr && firstErr.code === 1) {
      // Nếu trình duyệt đã cấp quyền (granted) mà vẫn trả code 1 -> do chưa bật Location trên hệ điều hành
      if (permState === "granted") {
        throw { reason: "GPS_OFF" };
      }
      throw { reason: "USER_REJECTED" };
    }

    // Bước 3: Dự phòng bằng định vị Wi-Fi/mạng trước khi kết luận chưa bật GPS
    try {
      return await getPositionAsync({
        enableHighAccuracy: false,
        timeout: 8000,
        maximumAge: 300000,
      });
    } catch (secondErr) {
      if (secondErr && secondErr.code === 1) {
        throw { reason: permState === "granted" ? "GPS_OFF" : "USER_REJECTED" };
      }
      if (secondErr && secondErr.code === 2) {
        throw { reason: "GPS_OFF" };
      }
      throw { reason: "TIMEOUT" };
    }
  }
}

export function ItemsExplorerMap({
  items,
  categories,
  selectedItem,
  onSelectItem,
  renderFavorite,
}) {
  const mapContainerRef = useRef(null);
  const mapRef = useRef(null);
  const markersLayerRef = useRef(null);
  const userLocationLayerRef = useRef(null);
  const locateReqIdRef = useRef(0);
  const [locating, setLocating] = useState(false);
  const [locateError, setLocateError] = useState("");

  useEffect(() => {
    if (!locateError) return undefined;
    const timer = window.setTimeout(() => setLocateError(""), 5000);
    return () => window.clearTimeout(timer);
  }, [locateError]);

  useEffect(() => {
    if (!navigator.permissions?.query) return undefined;
    let active = true;
    let permStatus = null;
    const handleChange = () => {
      if (active && permStatus?.state === "granted") {
        setLocateError("");
      }
    };
    navigator.permissions
      .query({ name: "geolocation" })
      .then((status) => {
        if (!active) return;
        permStatus = status;
        if (status.state === "granted") setLocateError("");
        status.addEventListener("change", handleChange);
      })
      .catch(() => {});
    return () => {
      active = false;
      permStatus?.removeEventListener("change", handleChange);
    };
  }, []);

  useEffect(() => {
    if (!mapContainerRef.current || mapRef.current) return undefined;
    const map = L.map(mapContainerRef.current, {
      center: DEFAULT_MAP_CENTER,
      zoom: DEFAULT_MAP_ZOOM,
      zoomControl: false,
    });
    L.control.zoom({ position: "bottomright" }).addTo(map);
    L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
      maxZoom: 19,
      attribution: "&copy; OpenStreetMap contributors",
    }).addTo(map);

    markersLayerRef.current = L.layerGroup().addTo(map);
    userLocationLayerRef.current = L.layerGroup().addTo(map);
    mapRef.current = map;

    return () => {
      map.remove();
      mapRef.current = null;
      markersLayerRef.current = null;
      userLocationLayerRef.current = null;
    };
  }, []);

  useEffect(() => {
    const map = mapRef.current;
    const layer = markersLayerRef.current;
    if (!map || !layer) return;

    layer.clearLayers();
    const bounds = [];

    items.forEach((item) => {
      const coords = resolveItemCoords(item);
      bounds.push(coords);
      const isSelected =
        selectedItem && String(selectedItem.itemId) === String(item.itemId);
      const marker = L.marker(coords, {
        icon: createItemPinIcon(item, isSelected),
        zIndexOffset: isSelected ? 1000 : 0,
      });
      marker.on("click", () => {
        onSelectItem(item);
        map.panTo(coords, { animate: true });
      });
      marker.addTo(layer);
    });

    if (bounds.length > 0 && !selectedItem) {
      map.fitBounds(bounds, { padding: [70, 70], maxZoom: 14 });
    }
  }, [items, selectedItem, onSelectItem]);

  function locateMe() {
    if (!mapRef.current || locating) return;
    if (!navigator.geolocation) {
      setLocateError("Trình duyệt không hỗ trợ định vị.");
      return;
    }

    const reqId = ++locateReqIdRef.current;
    setLocating(true);
    setLocateError("");

    function onSuccess(pos) {
      if (reqId !== locateReqIdRef.current) return;
      const lat = pos.coords.latitude;
      const lng = pos.coords.longitude;
      const accuracy = Math.min(pos.coords.accuracy || 50, 300);
      const layer = userLocationLayerRef.current;

      if (layer) {
        layer.clearLayers();
        L.circle([lat, lng], {
          radius: accuracy,
          color: "#2563eb",
          fillColor: "#3b82f6",
          fillOpacity: 0.15,
          weight: 1,
        }).addTo(layer);

        L.circleMarker([lat, lng], {
          radius: 8,
          color: "#ffffff",
          weight: 3,
          fillColor: "#2563eb",
          fillOpacity: 1,
        })
          .bindPopup("Vị trí hiện tại của bạn")
          .addTo(layer)
          .openPopup();
      }

      mapRef.current.setView([lat, lng], 15, { animate: true });
      setLocateError("");
      setLocating(false);
    }

    function showError(err) {
      if (reqId !== locateReqIdRef.current) return;
      console.error("[GeoError]", err.code, err.message);
      setLocating(false);
      setLocateError("Hãy bật cho phép quyền GPS");
    }

    function requestPosition(retried) {
      navigator.geolocation.getCurrentPosition(
        onSuccess,
        function (err) {
          if (reqId !== locateReqIdRef.current) return;
          if (!retried && err.code === 2) {
            window.setTimeout(function () {
              requestPosition(true);
            }, 500);
            return;
          }
          showError(err);
        },
        {
          enableHighAccuracy: false,
          timeout: 15000,
          maximumAge: 300000,
        },
      );
    }

    requestPosition(false);
  }

  const selectedCategory = categories.find(
    (c) => Number(c.categoryId) === Number(selectedItem?.categoryId),
  );
  const selectedImg = assetUrl(
    selectedItem?.imageUrl ||
      selectedItem?.image_url ||
      selectedItem?.thumbnailUrl ||
      "",
  );

  return (
    <div className="map-stage">
      <div ref={mapContainerRef} className="leaflet-canvas" />

      <div className="map-locate-wrap">
        {locateError && (
          <div className="map-locate-error" role="alert">
            <span>{locateError}</span>
            <button
              type="button"
              className="map-locate-error-close"
              aria-label="Đóng thông báo lỗi vị trí"
              onClick={() => setLocateError("")}
            >
              ×
            </button>
          </div>
        )}
        <button
          type="button"
          className="map-locate-btn"
          title="Về vị trí hiện tại của bạn"
          disabled={locating}
          onClick={locateMe}
        >
          {locating ? "Đang kiểm tra GPS..." : "◎ Vị trí của tôi"}
        </button>
      </div>

      {selectedItem && (
        <aside
          className="map-drawer"
          aria-label="Chi tiết vật phẩm trên bản đồ"
        >
          <button
            type="button"
            className="map-drawer-close"
            aria-label="Đóng bảng xem nhanh"
            onClick={() => onSelectItem(null)}
          >
            ×
          </button>
          <div className="map-drawer-visual">
            {selectedImg ? (
              <img src={selectedImg} alt={selectedItem.title} />
            ) : (
              <span aria-hidden="true">{itemEmoji(selectedItem)}</span>
            )}
          </div>
          <div className="map-drawer-body">
            <span className="eyebrow">
              {selectedCategory?.categoryName ||
                `Danh mục ${selectedItem.categoryId ?? ""}`}
            </span>
            <h3>{selectedItem.title}</h3>
            <div className="map-drawer-price">
              {formatMoney(selectedItem.estimatedValue)}
            </div>
            <div className="detail-tags">
              <span className="detail-tag">
                {conditionLabel(selectedItem.conditionStatus)}
              </span>
              <span className="detail-tag">
                {tradeLabel(selectedItem.tradeMethod)}
              </span>
            </div>
            <p className="map-drawer-location">
              📍{" "}
              {[selectedItem.district, selectedItem.city]
                .filter(Boolean)
                .join(", ") || "Chưa cập nhật khu vực"}
            </p>
            <p className="map-drawer-desc">
              {selectedItem.description || "Chưa có mô tả."}
            </p>
            {selectedItem.exchangePreference && (
              <div className="map-drawer-pref">
                <strong>Muốn đổi lấy:</strong> {selectedItem.exchangePreference}
              </div>
            )}
            <div className="map-drawer-actions">
              <a
                className="primary-btn"
                href={`${pageUrl("product")}?id=${encodeURIComponent(selectedItem.itemId)}`}
              >
                Xem chi tiết
              </a>
              <a className="ghost-btn" href={pageUrl("matches")}>
                Đề xuất đổi
              </a>
              {renderFavorite ? renderFavorite(selectedItem.itemId) : null}
            </div>
          </div>
        </aside>
      )}
    </div>
  );
}

export function LocationPickerMap({ latitude, longitude, onChange }) {
  const containerRef = useRef(null);
  const mapRef = useRef(null);
  const markerRef = useRef(null);

  useEffect(() => {
    if (!containerRef.current || mapRef.current) return undefined;
    const initial =
      Number.isFinite(Number(latitude)) && Number.isFinite(Number(longitude))
        ? [Number(latitude), Number(longitude)]
        : DEFAULT_MAP_CENTER;

    const map = L.map(containerRef.current, {
      center: initial,
      zoom: 13,
    });
    L.tileLayer(
      "https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png",
      {
        maxZoom: 19,
        attribution: "&copy; OpenStreetMap &copy; CARTO",
      },
    ).addTo(map);

    const pinIcon = L.divIcon({
      className: "tradehub-div-icon",
      html: `<div class="picker-pin">📍</div>`,
      iconSize: [32, 32],
      iconAnchor: [16, 30],
    });

    const marker = L.marker(initial, { icon: pinIcon, draggable: true }).addTo(
      map,
    );
    marker.on("dragend", () => {
      const pos = marker.getLatLng();
      onChange(Number(pos.lat.toFixed(6)), Number(pos.lng.toFixed(6)));
    });
    map.on("click", (event) => {
      marker.setLatLng(event.latlng);
      onChange(
        Number(event.latlng.lat.toFixed(6)),
        Number(event.latlng.lng.toFixed(6)),
      );
    });

    mapRef.current = map;
    markerRef.current = marker;
    return () => {
      map.remove();
      mapRef.current = null;
      markerRef.current = null;
    };
  }, []);

  useEffect(() => {
    if (
      mapRef.current &&
      markerRef.current &&
      Number.isFinite(Number(latitude)) &&
      Number.isFinite(Number(longitude))
    ) {
      const pos = [Number(latitude), Number(longitude)];
      markerRef.current.setLatLng(pos);
      mapRef.current.panTo(pos);
    }
  }, [latitude, longitude]);

  function pickCurrentLocation() {
    if (!navigator.geolocation) return;
    navigator.geolocation.getCurrentPosition((pos) => {
      onChange(
        Number(pos.coords.latitude.toFixed(6)),
        Number(pos.coords.longitude.toFixed(6)),
      );
    });
  }

  return (
    <div className="location-picker">
      <div className="location-picker-toolbar">
        <span>
          {latitude && longitude
            ? `Đã ghim tọa độ: ${latitude}, ${longitude}`
            : "Bấm lên bản đồ hoặc kéo ghim để đặt vị trí vật phẩm"}
        </span>
        <button
          type="button"
          className="ghost-btn"
          onClick={pickCurrentLocation}
        >
          ◎ Lấy vị trí hiện tại
        </button>
      </div>
      <div ref={containerRef} className="location-picker-map" />
    </div>
  );
}
