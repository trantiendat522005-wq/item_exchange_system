import React, { useEffect, useRef, useState } from "react";
import L from "leaflet";
import "leaflet/dist/leaflet.css";
import { normalizeLocationName } from "./locations.js";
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

export function ItemsExplorerMap({
  items,
  categories,
  selectedItem,
  onSelectItem,
  renderFavorite,
  renderPropose,
}) {
  const mapContainerRef = useRef(null);
  const mapRef = useRef(null);
  const markersLayerRef = useRef(null);
  const userLocationLayerRef = useRef(null);
  const locateReqIdRef = useRef(0);
  const [locating, setLocating] = useState(false);
  const [locateError, setLocateError] = useState("");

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

      if (isSelected) {
        L.circle(coords, {
          radius: 600,
          color: "#2563eb",
          fillColor: "#3b82f6",
          fillOpacity: 0.12,
          weight: 1.5,
          dashArray: "6 6",
        }).addTo(layer);
      }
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
          .bindPopup("Vị trí hiện tại của bạn📍")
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
      setLocateError("Cấp quyền GPS cho trình duyệt của bạn.");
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
          {locating ? "Đang định vị..." : "◎ Vị trí của tôi"}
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
                .join(", ") || "Chưa cập nhật khu vực"}{" "}
              (khu vực gần đúng)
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
              {renderPropose ? renderPropose(selectedItem) : null}
              {renderFavorite ? renderFavorite(selectedItem.itemId) : null}
            </div>
          </div>
        </aside>
      )}
    </div>
  );
}

function hasValidCoords(latitude, longitude) {
  return (
    latitude != null &&
    longitude != null &&
    latitude !== "" &&
    longitude !== "" &&
    Number.isFinite(Number(latitude)) &&
    Number.isFinite(Number(longitude))
  );
}

function clampLatLngToBounds(lat, lng, bounds) {
  const clampedLat = Math.min(
    bounds.getNorth(),
    Math.max(bounds.getSouth(), lat),
  );
  const clampedLng = Math.min(
    bounds.getEast(),
    Math.max(bounds.getWest(), lng),
  );
  return [Number(clampedLat.toFixed(6)), Number(clampedLng.toFixed(6))];
}

const CENTRALLY_RUN_CITIES = {
  "ho chi minh": "Thành phố Hồ Chí Minh",
  "ha noi": "Thành phố Hà Nội",
  "da nang": "Thành phố Đà Nẵng",
  "hai phong": "Thành phố Hải Phòng",
  "can tho": "Thành phố Cần Thơ",
  hue: "Thành phố Huế",
};

function formatCityForSearch(cityName) {
  const normalized = normalizeLocationName(cityName);
  return CENTRALLY_RUN_CITIES[normalized] || cityName.trim();
}

function pickBestAreaResult(rows) {
  if (!Array.isArray(rows) || rows.length === 0) return null;
  const adminMatch = rows.find(
    (row) =>
      row.class === "boundary" ||
      row.type === "administrative" ||
      row.type === "city" ||
      row.type === "province" ||
      row.type === "state" ||
      row.type === "county" ||
      row.type === "suburb",
  );
  return adminMatch || rows[0];
}

export function LocationPickerMap({
  latitude,
  longitude,
  city = "",
  district = "",
  address = "",
  onChange,
}) {
  const containerRef = useRef(null);
  const mapRef = useRef(null);
  const markerRef = useRef(null);
  const areaLayerRef = useRef(null);
  const allowedBoundsRef = useRef(null);
  const onChangeRef = useRef(onChange);
  const latestCoordsRef = useRef({ latitude, longitude });
  const applyPointRef = useRef(null);

  const [areaStatus, setAreaStatus] = useState("");
  const [pinWarning, setPinWarning] = useState("");
  const [searchingAddr, setSearchingAddr] = useState(false);

  const selectedAreaLabel = [district.trim(), city.trim()]
    .filter(Boolean)
    .join(", ");

  useEffect(() => {
    onChangeRef.current = onChange;
  }, [onChange]);

  useEffect(() => {
    latestCoordsRef.current = { latitude, longitude };
  }, [latitude, longitude]);

  function applyPoint(rawLat, rawLng, shouldPan = false, targetZoom = null) {
    const lat = Number(Number(rawLat).toFixed(6));
    const lng = Number(Number(rawLng).toFixed(6));
    const bounds = allowedBoundsRef.current;

    let finalLat = lat;
    let finalLng = lng;

    if (bounds && !bounds.contains([lat, lng])) {
      const clamped = clampLatLngToBounds(lat, lng, bounds);
      finalLat = clamped[0];
      finalLng = clamped[1];
      setPinWarning(
        `Vị trí ghim phải nằm trong khu vực ${selectedAreaLabel || "đã chọn"}. Ghim đã tự điều chỉnh về ranh giới khu vực.`,
      );
    } else {
      setPinWarning("");
    }

    if (markerRef.current) {
      markerRef.current.setLatLng([finalLat, finalLng]);
    }
    if (shouldPan && mapRef.current) {
      if (targetZoom != null) {
        mapRef.current.setView([finalLat, finalLng], targetZoom, {
          animate: true,
        });
      } else {
        mapRef.current.panTo([finalLat, finalLng], { animate: true });
      }
    }
    onChangeRef.current(finalLat, finalLng);
  }

  useEffect(() => {
    applyPointRef.current = applyPoint;
  });

  // 1. Khởi tạo bản đồ Leaflet
  useEffect(() => {
    if (!containerRef.current || mapRef.current) return undefined;
    const initial = hasValidCoords(latitude, longitude)
      ? [Number(latitude), Number(longitude)]
      : DEFAULT_MAP_CENTER;

    const map = L.map(containerRef.current, {
      center: initial,
      zoom: 13,
      maxBoundsViscosity: 0.85,
    });
    L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
      maxZoom: 19,
      attribution: "&copy; OpenStreetMap contributors",
    }).addTo(map);

    areaLayerRef.current = L.layerGroup().addTo(map);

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
      applyPointRef.current(pos.lat, pos.lng, false);
    });
    map.on("click", (event) => {
      applyPointRef.current(event.latlng.lat, event.latlng.lng, false);
    });

    mapRef.current = map;
    markerRef.current = marker;

    const resizeTimer = window.setTimeout(() => {
      map.invalidateSize();
    }, 150);

    return () => {
      window.clearTimeout(resizeTimer);
      map.remove();
      mapRef.current = null;
      markerRef.current = null;
      areaLayerRef.current = null;
      allowedBoundsRef.current = null;
    };
  }, []);

  // 2. Đồng bộ ghim khi mở sửa bài hoặc sau khi reset form
  useEffect(() => {
    if (!mapRef.current || !markerRef.current) return;
    if (hasValidCoords(latitude, longitude)) {
      const pos = [Number(latitude), Number(longitude)];
      markerRef.current.setLatLng(pos);
      mapRef.current.panTo(pos);
    } else if (!allowedBoundsRef.current) {
      markerRef.current.setLatLng(DEFAULT_MAP_CENTER);
      mapRef.current.setView(DEFAULT_MAP_CENTER, 13);
    }
  }, [latitude, longitude]);

  // 3. Tự động nhảy khu vực và vẽ khung giới hạn khi chọn Thành phố / Quận huyện (kiểu Shopee)
  useEffect(() => {
    const cleanCity = city.trim();
    const cleanDistrict = district.trim();
    const areaLabel = [cleanDistrict, cleanCity].filter(Boolean).join(", ");
    const map = mapRef.current;
    const areaLayer = areaLayerRef.current;

    if (!cleanCity) {
      allowedBoundsRef.current = null;
      if (areaLayer) areaLayer.clearLayers();
      if (map) map.setMaxBounds(null);
      setAreaStatus("");
      setPinWarning("");
      return undefined;
    }

    const controller = new AbortController();
    const timer = window.setTimeout(async () => {
      const searchCity = formatCityForSearch(cleanCity);
      const query = [cleanDistrict, searchCity, "Việt Nam"]
        .filter(Boolean)
        .join(", ");
      setAreaStatus(`Đang định vị khu vực ${areaLabel}...`);
      setPinWarning("");

      try {
        const res = await fetch(
          `https://nominatim.openstreetmap.org/search?format=json&limit=5&countrycodes=vn&q=${encodeURIComponent(query)}`,
          {
            signal: controller.signal,
            headers: { Accept: "application/json" },
          },
        );
        if (!res.ok) throw new Error("Geocode failed");
        const rows = await res.json();
        const top = pickBestAreaResult(rows);

        if (!top) {
          setAreaStatus(
            `Không tìm thấy ranh giới tự động cho "${areaLabel}". Bạn có thể kéo ghim thủ công.`,
          );
          allowedBoundsRef.current = null;
          if (areaLayerRef.current) areaLayerRef.current.clearLayers();
          if (mapRef.current) mapRef.current.setMaxBounds(null);
          return;
        }

        const centerLat = Number(Number(top.lat).toFixed(6));
        const centerLng = Number(Number(top.lon).toFixed(6));

        let areaBounds = null;
        if (Array.isArray(top.boundingbox) && top.boundingbox.length === 4) {
          const south = Number(top.boundingbox[0]);
          const north = Number(top.boundingbox[1]);
          const west = Number(top.boundingbox[2]);
          const east = Number(top.boundingbox[3]);
          if (
            Number.isFinite(south) &&
            Number.isFinite(north) &&
            Number.isFinite(west) &&
            Number.isFinite(east) &&
            north > south &&
            east > west
          ) {
            areaBounds = L.latLngBounds([south, west], [north, east]).pad(0.05);
          }
        }
        if (!areaBounds) {
          const delta = cleanDistrict ? 0.035 : 0.12;
          areaBounds = L.latLngBounds(
            [centerLat - delta, centerLng - delta],
            [centerLat + delta, centerLng + delta],
          );
        }

        allowedBoundsRef.current = areaBounds;

        if (areaLayerRef.current) {
          areaLayerRef.current.clearLayers();
          L.rectangle(areaBounds, {
            color: "#16a34a",
            weight: 1.5,
            dashArray: "6 6",
            fillColor: "#22c55e",
            fillOpacity: 0.07,
            interactive: false,
          }).addTo(areaLayerRef.current);
        }

        if (mapRef.current) {
          mapRef.current.setMaxBounds(areaBounds.pad(0.25));
          mapRef.current.fitBounds(areaBounds, {
            padding: [20, 20],
            maxZoom: cleanDistrict ? 14 : 12,
          });
        }

        const current = latestCoordsRef.current;
        const alreadyInside =
          hasValidCoords(current.latitude, current.longitude) &&
          areaBounds.contains([
            Number(current.latitude),
            Number(current.longitude),
          ]);

        if (!alreadyInside) {
          if (markerRef.current) {
            markerRef.current.setLatLng([centerLat, centerLng]);
          }
          onChangeRef.current(centerLat, centerLng);
        }

        setAreaStatus(`Đang giới hạn ghim quanh khu vực: ${areaLabel}`);
      } catch (err) {
        if (err.name === "AbortError") return;
        setAreaStatus(
          "Không tải được ranh giới bản đồ lúc này. Bạn vẫn có thể ghim trực tiếp.",
        );
      }
    }, 600);

    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [city, district]);

  // 4. Tìm nhanh ghim theo ô Địa chỉ chi tiết (vẫn giữ trong vùng đã chọn)
  async function locateByAddress() {
    const queryParts = [
      address.trim(),
      district.trim(),
      formatCityForSearch(city),
      "Việt Nam",
    ].filter(Boolean);
    if (queryParts.length <= 1 || searchingAddr) return;

    setSearchingAddr(true);
    setPinWarning("");
    try {
      const res = await fetch(
        `https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=vn&q=${encodeURIComponent(queryParts.join(", "))}`,
        { headers: { Accept: "application/json" } },
      );
      if (!res.ok) throw new Error("Geocode failed");
      const rows = await res.json();
      if (!Array.isArray(rows) || rows.length === 0) {
        setPinWarning(
          "Không tìm thấy địa chỉ chi tiết trên bản đồ. Hãy kéo ghim thủ công trong khung xanh.",
        );
        return;
      }
      applyPoint(Number(rows[0].lat), Number(rows[0].lon), true, 16);
    } catch {
      setPinWarning("Không tra cứu được địa chỉ lúc này. Hãy thử lại sau.");
    } finally {
      setSearchingAddr(false);
    }
  }

  function pickCurrentLocation() {
    if (!navigator.geolocation) return;
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        applyPoint(pos.coords.latitude, pos.coords.longitude, true, 15);
      },
      () => {
        setPinWarning("Không lấy được vị trí hiện tại từ trình duyệt.");
      },
      { enableHighAccuracy: false, timeout: 15000, maximumAge: 300000 },
    );
  }

  return (
    <div className="location-picker">
      <div className="location-picker-toolbar">
        <span>
          {hasValidCoords(latitude, longitude)
            ? `Đã ghim tọa độ: ${latitude}, ${longitude}`
            : "Chọn Thành phố / Quận hoặc bấm lên bản đồ để ghim vị trí"}
        </span>
        <div className="location-picker-actions">
          {address.trim() && city.trim() && (
            <button
              type="button"
              className="ghost-btn"
              disabled={searchingAddr}
              onClick={locateByAddress}
            >
              {searchingAddr ? "Đang tìm..." : "🔍 Ghim theo địa chỉ"}
            </button>
          )}
          <button
            type="button"
            className="ghost-btn"
            onClick={pickCurrentLocation}
          >
            ◎ Lấy vị trí hiện tại
          </button>
        </div>
      </div>
      {areaStatus && <div className="location-picker-status">{areaStatus}</div>}
      {pinWarning && (
        <div className="location-picker-warning" role="alert">
          ⚠️ {pinWarning}
        </div>
      )}
      <div ref={containerRef} className="location-picker-map" />
    </div>
  );
}
