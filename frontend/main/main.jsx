import React, { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import { Client } from "@stomp/stompjs";
import {
  categoriesFromItems,
  categoryEmoji,
  assetUrl,
  clearSession,
  conditionLabel,
  formValues,
  formatMoney,
  isOwnChatMessage,
  itemEmoji,
  itemStatusLabel,
  notificationMessageFromEvent,
  pageUrl,
  PROFILE_KEY,
  profileAvatarUrl,
  profileDisplayName,
  profileInitial,
  request,
  SITE_NAME,
  storeProfile,
  TOKEN_KEY,
  tradeLabel,
  WS_BASE,
} from "./app.js";
import {
  districtsForCity,
  fetchCityLocations,
  normalizeLocationName,
} from "./locations.js";
import "./app.css";
import { ItemsExplorerMap, LocationPickerMap } from "./ItemMap.jsx";

const ownerIdStorageKey = (username) =>
  `doi-do-owner-id:${encodeURIComponent(username)}`;
const favoritesStorageKey = (username) =>
  `doi-do-favorites:${encodeURIComponent(username)}`;
const exchangeConfirmationStorageKey = "doi-do-exchange-confirmation";

// Lấy URL ảnh đại diện của món đồ và chuẩn hóa qua assetUrl.
function itemImageUrl(item) {
  const raw =
    item?.imageUrl ||
    item?.image_url ||
    item?.thumbnailUrl ||
    item?.images?.[0]?.imageUrl ||
    "";
  return assetUrl(raw);
}

// Hiển thị avatar và tự fallback về chữ cái đầu nếu ảnh cũ bị lỗi.
function AvatarImage({ src, alt = "", fallback }) {
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    setFailed(false);
  }, [src]);

  if (!src || failed) return fallback;
  return <img src={src} alt={alt} onError={() => setFailed(true)} />;
}

// Đọc tên người dùng hiện tại từ hồ sơ đã lưu an toàn.
function currentUsername() {
  try {
    return (
      JSON.parse(localStorage.getItem(PROFILE_KEY) || "null")?.username || ""
    );
  } catch {
    return "";
  }
}

// Đọc danh sách mã sản phẩm đã lưu yêu thích của một tài khoản.
function readFavoriteIds(username) {
  if (!username) return [];
  try {
    const savedIds = JSON.parse(
      localStorage.getItem(favoritesStorageKey(username)) || "[]",
    );
    return Array.isArray(savedIds) ? savedIds.map(String) : [];
  } catch {
    return [];
  }
}

// Hiển thị thông báo nội tuyến với vai trò hỗ trợ tiếp cận.
function Notice({ message, error = false }) {
  return (
    <p className={`notice${error ? " error" : ""}`} role="status">
      {message}
    </p>
  );
}

// Hiển thị thông báo nổi tạm thời, trừ trường hợp lỗi cần người dùng đóng.
function ToastNotice({ message, error = false }) {
  const [visible, setVisible] = useState(false);
  useEffect(() => {
    if (!message) {
      setVisible(false);
      return undefined;
    }
    setVisible(true);
    if (error) return undefined;
    const timer = window.setTimeout(() => setVisible(false), 3500);
    return () => window.clearTimeout(timer);
  }, [message, error]);
  if (!message || !visible) return null;
  return (
    <div
      className={`toast${error ? " error" : ""}`}
      role={error ? "alert" : "status"}
    >
      <span>{message}</span>
      <button
        type="button"
        aria-label="Đóng thông báo"
        onClick={() => setVisible(false)}
      >
        ×
      </button>
    </div>
  );
}

// Vẽ logo thương hiệu bằng SVG để tái sử dụng ở nhiều khu vực.
function BrandMark() {
  return (
    <span className="brand-mark" aria-hidden="true">
      <svg viewBox="0 0 32 32" focusable="false">
        <path
          d="M7.5 12.5a9.5 9.5 0 0 1 16-5.8l2.2 2.1M25.5 19.5a9.5 9.5 0 0 1-16 5.8l-2.2-2.1"
          fill="none"
          stroke="currentColor"
          strokeLinecap="round"
          strokeLinejoin="round"
          strokeWidth="2.2"
        />
        <path
          d="m22.5 5.7 3.4 3.1-4.6.4M9.5 26.3l-3.4-3.1 4.6-.4"
          fill="none"
          stroke="currentColor"
          strokeLinecap="round"
          strokeLinejoin="round"
          strokeWidth="2.2"
        />
        <path
          d="m11.2 13.2 4.8-2.5 4.8 2.5v5.6L16 21.3l-4.8-2.5zM11.2 13.2 16 16l4.8-2.8M16 16v5.3"
          fill="none"
          stroke="currentColor"
          strokeLinecap="round"
          strokeLinejoin="round"
          strokeWidth="1.6"
        />
      </svg>
    </span>
  );
}

// Quản lý trạng thái phiên đăng nhập và đồng bộ khi dữ liệu xác thực thay đổi.
function useSession() {
  const [loggedIn, setLoggedIn] = useState(
    Boolean(localStorage.getItem(TOKEN_KEY)),
  );
  const [profile, setProfile] = useState(() => {
    try {
      return JSON.parse(localStorage.getItem(PROFILE_KEY) || "null");
    } catch {
      localStorage.removeItem(PROFILE_KEY);
      return null;
    }
  });
  useEffect(() => {
    const refresh = () => {
      setLoggedIn(Boolean(localStorage.getItem(TOKEN_KEY)));
      try {
        setProfile(JSON.parse(localStorage.getItem(PROFILE_KEY) || "null"));
      } catch {
        localStorage.removeItem(PROFILE_KEY);
        setProfile(null);
      }
    };
    window.addEventListener("authchange", refresh);
    window.addEventListener("storage", refresh);
    return () => {
      window.removeEventListener("authchange", refresh);
      window.removeEventListener("storage", refresh);
    };
  }, []);
  return { loggedIn, profile };
}

// Mở cuộc trò chuyện phù hợp với yêu cầu trao đổi đã chọn.
function openDealConversation(deal) {
  if (!deal?.conversationId) return;
  const partnerIsRequester = !deal.initiatedByMe;
  const params = new URLSearchParams({
    conversationId: String(deal.conversationId),
    dealId: String(deal.dealId),
    partnerId: String(partnerIsRequester ? deal.requesterId : deal.receiverId),
    partnerUsername: partnerIsRequester
      ? deal.requesterUsername || ""
      : deal.receiverUsername || "",
    partnerName: partnerIsRequester
      ? deal.requesterName || deal.requesterUsername || "Người trao đổi"
      : deal.receiverName || deal.receiverUsername || "Người trao đổi",
    offeredItemId: String(deal.offeredItemId || ""),
    targetItemId: String(deal.targetItemId || ""),
    myOfferTitle: deal.offeredItemTitle || "",
    targetItemTitle: deal.targetItemTitle || "",
  });
  window.location.assign(`${pageUrl("messages")}?${params.toString()}`);
}

// Hiển thị điều hướng, hồ sơ và thông báo; đồng bộ dữ liệu yêu cầu trao đổi.
function Header() {
  const { loggedIn, profile } = useSession();
  const page = document.body.dataset.page;
  // Các state điều khiển menu, danh sách thông báo và hành động yêu cầu đang xử lý.
  const [profileMenuOpen, setProfileMenuOpen] = useState(false);
  const [profileLoadError, setProfileLoadError] = useState("");
  const [notificationMenuOpen, setNotificationMenuOpen] = useState(false);
  const [notifications, setNotifications] = useState([]);
  const [deals, setDeals] = useState([]);
  const [notificationError, setNotificationError] = useState("");
  const [notificationToast, setNotificationToast] = useState(null);
  const [busyDealAction, setBusyDealAction] = useState("");
  const profileMenuRef = React.useRef(null);
  const notificationMenuRef = React.useRef(null);
  const accountUrl =
    page === "post"
      ? pageUrl("account", "?next=post-item.html")
      : page === "matches"
        ? pageUrl("account", "?next=matches.html")
        : page === "profile"
          ? pageUrl("account", "?next=profile.html")
          : pageUrl("account");
  const isAdmin = profile?.roleName === "ROLE_ADMIN";
  const incomingPendingDeals = deals.filter(
    (deal) => deal.status === "PENDING" && !deal.initiatedByMe,
  );
  const pendingDealIds = new Set(
    incomingPendingDeals.map((deal) => String(deal.dealId)),
  );
  const visibleNotifications = notifications.filter(
    (notification) =>
      notification.type !== "DEAL_REQUEST" ||
      !pendingDealIds.has(String(notification.referenceId)),
  );
  const unreadNotificationCount = notifications.filter(
    (notification) => !notification.isRead,
  ).length;

  // Tải đồng thời thông báo và yêu cầu trao đổi để đồng bộ header.
  async function refreshNotifications(active = true) {
    try {
      const [notificationResult, dealResult] = await Promise.all([
        request("/api/notifications"),
        request("/api/deals"),
      ]);
      if (active) {
        setNotifications(
          Array.isArray(notificationResult?.data)
            ? notificationResult.data
            : [],
        );
        setDeals(Array.isArray(dealResult?.data) ? dealResult.data : []);
        setNotificationError("");
      }
    } catch (error) {
      if (active) setNotificationError(error.message);
    }
  }

  useEffect(() => {
    if (!loggedIn || profile?.roleName) return undefined;
    let active = true;
    request("/api/users/me")
      .then((result) => {
        if (!active || !result?.data) return;
        storeProfile(result.data);
        setProfileLoadError("");
      })
      .catch((error) => {
        if (active) setProfileLoadError(error.message);
      });
    return () => {
      active = false;
    };
  }, [loggedIn, profile?.roleName]);
  useEffect(() => {
    if (!loggedIn) {
      setNotifications([]);
      setDeals([]);
      setNotificationMenuOpen(false);
      return undefined;
    }
    let active = true;
    const refresh = () => refreshNotifications(active);
    const handleNotification = (event) => {
      setNotificationToast({
        message: notificationMessageFromEvent(event.detail),
        id: Date.now(),
      });
      refresh();
    };
    window.addEventListener("notificationreceived", handleNotification);
    window.addEventListener("matchrequestchange", refresh);
    refresh();
    return () => {
      active = false;
      window.removeEventListener("notificationreceived", handleNotification);
      window.removeEventListener("matchrequestchange", refresh);
    };
  }, [loggedIn]);
  useEffect(() => {
    if (!profileMenuOpen) return undefined;
    const closeOnOutsideClick = (event) => {
      if (!profileMenuRef.current?.contains(event.target))
        setProfileMenuOpen(false);
    };
    const closeOnEscape = (event) => {
      if (event.key === "Escape") setProfileMenuOpen(false);
    };
    document.addEventListener("pointerdown", closeOnOutsideClick);
    document.addEventListener("keydown", closeOnEscape);
    return () => {
      document.removeEventListener("pointerdown", closeOnOutsideClick);
      document.removeEventListener("keydown", closeOnEscape);
    };
  }, [profileMenuOpen]);
  useEffect(() => {
    if (!notificationMenuOpen) return undefined;
    const closeOnOutsideClick = (event) => {
      if (!notificationMenuRef.current?.contains(event.target))
        setNotificationMenuOpen(false);
    };
    const closeOnEscape = (event) => {
      if (event.key === "Escape") setNotificationMenuOpen(false);
    };
    document.addEventListener("pointerdown", closeOnOutsideClick);
    document.addEventListener("keydown", closeOnEscape);
    return () => {
      document.removeEventListener("pointerdown", closeOnOutsideClick);
      document.removeEventListener("keydown", closeOnEscape);
    };
  }, [notificationMenuOpen]);

  // Đánh dấu thông báo đã đọc và điều hướng tới nội dung liên quan.
  async function openNotification(notification) {
    if (!notification.isRead) {
      try {
        await request(
          `/api/notifications/${notification.notificationId}/read`,
          {
            method: "POST",
          },
        );
        setNotifications((current) =>
          current.map((item) =>
            item.notificationId === notification.notificationId
              ? { ...item, isRead: true }
              : item,
          ),
        );
        setNotificationError("");
      } catch (error) {
        setNotificationError(error.message);
        return;
      }
    }
    if (
      notification.type === "NEW_MESSAGE" &&
      notification.referenceId != null
    ) {
      setNotificationMenuOpen(false);
      const params = new URLSearchParams({
        conversationId: String(notification.referenceId),
      });
      window.location.assign(`${pageUrl("messages")}?${params.toString()}`);
    }
  }

  // Chấp nhận hoặc từ chối yêu cầu trao đổi và làm mới dữ liệu.
  async function respondToHeaderDeal(deal, action) {
    const actionKey = `${deal.dealId}-${action}`;
    setBusyDealAction(actionKey);
    setNotificationError("");
    try {
      const result = await request(`/api/deals/${deal.dealId}/${action}`, {
        method: "POST",
      });
      const updatedDeal = result?.data || result;
      const relatedNotifications = notifications.filter(
        (notification) =>
          notification.type === "DEAL_REQUEST" &&
          String(notification.referenceId) === String(deal.dealId) &&
          !notification.isRead,
      );
      let markReadError = "";
      for (const notification of relatedNotifications) {
        try {
          await request(
            `/api/notifications/${notification.notificationId}/read`,
            { method: "POST" },
          );
        } catch (error) {
          markReadError = error.message;
        }
      }
      await refreshNotifications();
      if (markReadError) {
        setNotificationError(
          `Đã cập nhật yêu cầu nhưng chưa đánh dấu được thông báo đã đọc: ${markReadError}`,
        );
      }
      if (action === "accept") {
        const acceptedDeal = {
          ...deal,
          ...updatedDeal,
          initiatedByMe: false,
        };
        if (!acceptedDeal.conversationId) {
          setNotificationError(
            "Yêu cầu đã được chấp nhận nhưng máy chủ chưa trả về cuộc trò chuyện.",
          );
          return;
        }
        openDealConversation(acceptedDeal);
      }
    } catch (error) {
      setNotificationError(error.message);
      await refreshNotifications();
    } finally {
      setBusyDealAction("");
    }
  }

  // Đăng xuất, xóa phiên và chuyển về trang đăng nhập.
  function logout() {
    clearSession();
    window.location.href = pageUrl("index");
  }
  return (
    <header className="site-header">
      <div className="shell topbar">
        <a className="brand" href={pageUrl("index")} aria-label={SITE_NAME}>
          <BrandMark />
          <span>{SITE_NAME}</span>
        </a>
        <nav aria-label="Điều hướng chính">
          <a
            className={`nav-btn ${["catalog", "category", "product"].includes(page) ? "active" : ""}`}
            href={pageUrl("index")}
          >
            Khám phá
          </a>
          <a
            className={`nav-btn ${page === "matches" ? "active" : ""}`}
            href={pageUrl("matches")}
          >
            Tìm món phù hợp
          </a>
          {loggedIn && (
            <a
              className={`nav-btn ${page === "messages" ? "active" : ""}`}
              href={pageUrl("messages")}
            >
              Tin nhắn
            </a>
          )}
        </nav>
        <div className="user-actions">
          {loggedIn ? (
            <>
              <div className="notification-menu" ref={notificationMenuRef}>
                <button
                  className="notification-trigger"
                  type="button"
                  aria-label={`Thông báo${unreadNotificationCount ? `, ${unreadNotificationCount} chưa đọc` : ""}`}
                  aria-haspopup="dialog"
                  aria-expanded={notificationMenuOpen}
                  aria-controls="notification-dropdown"
                  onClick={() => {
                    const opening = !notificationMenuOpen;
                    setNotificationMenuOpen(opening);
                    if (opening) refreshNotifications();
                  }}
                >
                  <span aria-hidden="true">🔔</span>
                  {unreadNotificationCount > 0 && (
                    <span className="notification-badge">
                      {unreadNotificationCount > 99
                        ? "99+"
                        : unreadNotificationCount}
                    </span>
                  )}
                </button>
                {notificationMenuOpen && (
                  <section
                    className="notification-dropdown"
                    id="notification-dropdown"
                    role="dialog"
                    aria-label="Thông báo"
                  >
                    <div className="notification-dropdown-heading">
                      <strong>Thông báo</strong>
                      <button
                        type="button"
                        aria-label="Đóng thông báo"
                        onClick={() => setNotificationMenuOpen(false)}
                      >
                        ×
                      </button>
                    </div>
                    {notificationError && (
                      <p className="notification-error" role="alert">
                        {notificationError}
                      </p>
                    )}
                    {incomingPendingDeals.length > 0 && (
                      <div className="notification-deal-list">
                        {incomingPendingDeals.map((deal) => (
                          <article
                            className="notification-deal"
                            key={deal.dealId}
                          >
                            <strong>
                              {deal.requesterName ||
                                deal.requesterUsername ||
                                "Người dùng"}{" "}
                              muốn trao đổi
                            </strong>
                            <span>
                              {deal.offeredItemTitle || "Món đồ đề xuất"}{" "}
                              <span aria-hidden="true">↔</span>{" "}
                              {deal.targetItemTitle || "Món đồ của bạn"}
                            </span>
                            <div className="notification-deal-actions">
                              <button
                                type="button"
                                disabled={Boolean(busyDealAction)}
                                onClick={() =>
                                  respondToHeaderDeal(deal, "accept")
                                }
                              >
                                {busyDealAction === `${deal.dealId}-accept`
                                  ? "Đang xử lý..."
                                  : "Chấp nhận"}
                              </button>
                              <button
                                type="button"
                                disabled={Boolean(busyDealAction)}
                                onClick={() =>
                                  respondToHeaderDeal(deal, "reject")
                                }
                              >
                                {busyDealAction === `${deal.dealId}-reject`
                                  ? "Đang xử lý..."
                                  : "Từ chối"}
                              </button>
                            </div>
                          </article>
                        ))}
                      </div>
                    )}
                    {visibleNotifications.length ? (
                      <div className="notification-list">
                        {visibleNotifications.map((notification) => (
                          <button
                            className={`notification-item${notification.isRead ? "" : " unread"}`}
                            type="button"
                            key={notification.notificationId}
                            onClick={() => openNotification(notification)}
                          >
                            <strong>{notification.title}</strong>
                            <span>{notification.content}</span>
                            <time>
                              {notification.createdAt
                                ? new Date(
                                    notification.createdAt,
                                  ).toLocaleString("vi-VN")
                                : ""}
                            </time>
                          </button>
                        ))}
                      </div>
                    ) : incomingPendingDeals.length === 0 &&
                      !notificationError ? (
                      <p className="notification-empty">
                        Chưa có thông báo nào.
                      </p>
                    ) : null}
                  </section>
                )}
              </div>
              <div className="profile-menu" ref={profileMenuRef}>
                <button
                  className={`profile-link profile-menu-trigger${page === "profile" ? " active" : ""}`}
                  type="button"
                  aria-haspopup="menu"
                  aria-expanded={profileMenuOpen}
                  aria-controls="profile-dropdown"
                  onClick={() => setProfileMenuOpen((open) => !open)}
                >
                  <span className="header-avatar">
                    <AvatarImage
                      src={assetUrl(profileAvatarUrl(profile))}
                      fallback={profileInitial(profile)}
                    />
                  </span>
                  <span>{profileDisplayName(profile)}</span>
                  <span className="profile-menu-chevron" aria-hidden="true">
                    ⌄
                  </span>
                </button>
                {profileMenuOpen && (
                  <div
                    className="profile-dropdown"
                    id="profile-dropdown"
                    role="menu"
                    aria-label="Tùy chọn tài khoản"
                  >
                    <div className="profile-dropdown-heading">
                      <strong>{profileDisplayName(profile)}</strong>
                      <span>@{profile?.username}</span>
                    </div>
                    {profileLoadError && (
                      <p className="profile-dropdown-error" role="alert">
                        {profileLoadError}
                      </p>
                    )}
                    <a
                      href={`${pageUrl("profile")}#settings`}
                      role="menuitem"
                      onClick={() => setProfileMenuOpen(false)}
                    >
                      ⚙ Cài đặt & tùy chỉnh
                    </a>
                    {isAdmin && (
                      <a
                        href={pageUrl("admin")}
                        role="menuitem"
                        onClick={() => setProfileMenuOpen(false)}
                      >
                        ◈ Dashboard quản trị
                      </a>
                    )}
                    <button
                      className="profile-dropdown-logout"
                      type="button"
                      role="menuitem"
                      onClick={logout}
                    >
                      ↪ Đăng xuất
                    </button>
                  </div>
                )}
              </div>
              <a className="primary-btn" href={pageUrl("post-item")}>
                + Đăng bài
              </a>
            </>
          ) : (
            <>
              <a className="ghost-btn" href={accountUrl}>
                Đăng nhập
              </a>
              <a className="primary-btn" href={accountUrl}>
                Tạo tài khoản
              </a>
            </>
          )}
        </div>
      </div>
      <ToastNotice
        key={notificationToast?.id || "no-notification"}
        message={notificationToast?.message || ""}
      />
    </header>
  );
}

// Hiển thị phần chân trang chung và các liên kết chính.
function Footer() {
  return (
    <footer className="site-footer">
      <div className="shell footer-main">
        <div className="footer-about">
          <a className="brand footer-brand" href={pageUrl("index")}>
            <BrandMark />
            <span>{SITE_NAME}</span>
          </a>
          <p>
            Đăng món đồ bạn không còn dùng, tìm món phù hợp và trao đổi với cộng
            đồng.
          </p>
        </div>
        <div className="footer-links">
          <strong>Khám phá</strong>
          <a href={pageUrl("index")}>Danh sách sản phẩm</a>
          <a href={pageUrl("matches")}>Tìm món phù hợp</a>
        </div>
        <div className="footer-links">
          <strong>Tài khoản</strong>
          <a href={pageUrl("post-item")}>Đăng món đồ</a>
          <a href={pageUrl("profile")}>Trang cá nhân</a>
        </div>
      </div>
      <div className="shell footer-bottom">
        <span>
          © {new Date().getFullYear()} {SITE_NAME}
        </span>
        <span>Trao món tốt, gặp người hợp.</span>
      </div>
    </footer>
  );
}

// Cho phép người dùng lưu hoặc bỏ lưu một món đồ theo tài khoản hiện tại.
function FavoriteButton({ itemId }) {
  const [username, setUsername] = useState(currentUsername);
  const [favoriteIds, setFavoriteIds] = useState(() =>
    readFavoriteIds(username),
  );
  const isFavorite = favoriteIds.includes(String(itemId));

  useEffect(() => {
    const syncFavorites = () => {
      const currentUser = currentUsername();
      setUsername(currentUser);
      setFavoriteIds(readFavoriteIds(currentUser));
    };
    window.addEventListener("authchange", syncFavorites);
    window.addEventListener("favoriteschange", syncFavorites);
    window.addEventListener("storage", syncFavorites);
    return () => {
      window.removeEventListener("authchange", syncFavorites);
      window.removeEventListener("favoriteschange", syncFavorites);
      window.removeEventListener("storage", syncFavorites);
    };
  }, []);

  // Cập nhật trạng thái yêu thích trong bộ nhớ theo tài khoản hiện tại.
  function toggleFavorite() {
    if (!username) return;
    const currentIds = readFavoriteIds(username);
    const nextIds = isFavorite
      ? currentIds.filter((id) => id !== String(itemId))
      : [...new Set([...currentIds, String(itemId)])];
    localStorage.setItem(
      favoritesStorageKey(username),
      JSON.stringify(nextIds),
    );
    setFavoriteIds(nextIds);
    window.dispatchEvent(new Event("favoriteschange"));
  }

  return (
    <button
      className={`favorite-btn${isFavorite ? " active" : ""}`}
      type="button"
      disabled={!username}
      aria-pressed={isFavorite}
      aria-label={isFavorite ? "Bỏ khỏi món đã lưu" : "Lưu vào món yêu thích"}
      title={username ? "" : "Đăng nhập để lưu món đồ"}
      onClick={toggleFavorite}
    >
      {isFavorite ? "♥ Đã lưu" : "♡ Yêu thích"}
    </button>
  );
}

// Mở hộp thoại chọn món của bạn và gửi trực tiếp yêu cầu trao đổi (PENDING) tới chủ món.
function ProposeExchangeButton({
  targetItem,
  buttonClass = "primary-btn",
  label = "Đề xuất trao đổi",
}) {
  const { loggedIn, profile } = useSession();
  const [open, setOpen] = useState(false);
  const [ownItems, setOwnItems] = useState([]);
  const [loadingOwn, setLoadingOwn] = useState(false);
  const [selectedOfferId, setSelectedOfferId] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [statusMsg, setStatusMsg] = useState("");
  const [isError, setIsError] = useState(false);
  const [sentPending, setSentPending] = useState(false);

  const myUserId = profile?.userId ?? profile?.id ?? null;
  const isOwnItem =
    loggedIn &&
    myUserId != null &&
    targetItem?.userId != null &&
    String(myUserId) === String(targetItem.userId);

  useEffect(() => {
    setOpen(false);
    setStatusMsg("");
    setIsError(false);
    setSentPending(false);
  }, [targetItem?.itemId]);

  useEffect(() => {
    if (!open || !loggedIn) return undefined;
    let active = true;
    setLoadingOwn(true);
    setStatusMsg("");
    setIsError(false);

    request("/api/items/mine")
      .then((result) => {
        if (!active) return;
        const available = (
          Array.isArray(result?.data) ? result.data : []
        ).filter(
          (entry) =>
            entry.status === "AVAILABLE" &&
            String(entry.itemId) !== String(targetItem?.itemId),
        );
        setOwnItems(available);
        setSelectedOfferId(available.length ? String(available[0].itemId) : "");
      })
      .catch((error) => {
        if (!active) return;
        setStatusMsg(error.message);
        setIsError(true);
      })
      .finally(() => {
        if (active) setLoadingOwn(false);
      });

    return () => {
      active = false;
    };
  }, [open, loggedIn, targetItem?.itemId]);

  function handleOpen() {
    if (!loggedIn) {
      window.location.href = pageUrl("account");
      return;
    }
    setOpen(true);
  }

  async function submitProposal(event) {
    event.preventDefault();
    if (!selectedOfferId || !targetItem?.itemId || submitting) return;
    setSubmitting(true);
    setStatusMsg("");
    setIsError(false);
    try {
      const result = await request("/api/deals", {
        method: "POST",
        body: JSON.stringify({
          offeredItemId: Number(selectedOfferId),
          requestedItemId: Number(targetItem.itemId),
        }),
      });
      const deal = result?.data || result;
      setSentPending(true);
      setStatusMsg(
        deal?.status === "ACCEPTED"
          ? "Yêu cầu đã được chấp nhận. Bạn có thể vào mục Tin nhắn để trao đổi."
          : "Đã gửi đề xuất trao đổi (Đang chờ chủ sở hữu chấp nhận).",
      );
      setIsError(false);
      window.dispatchEvent(new CustomEvent("matchrequestchange"));
    } catch (error) {
      setStatusMsg(error.message);
      setIsError(true);
    } finally {
      setSubmitting(false);
    }
  }

  if (isOwnItem) {
    return (
      <button type="button" className={buttonClass} disabled>
        Món đồ của bạn
      </button>
    );
  }

  return (
    <>
      <button
        type="button"
        className={buttonClass}
        disabled={sentPending}
        onClick={handleOpen}
      >
        {sentPending ? "⏳ Đang chờ duyệt" : label}
      </button>

      {open && (
        <div
          className="propose-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Đề xuất trao đổi"
          onClick={(event) => {
            if (event.target === event.currentTarget) setOpen(false);
          }}
        >
          <div className="propose-modal form-card">
            <div className="propose-modal-header">
              <div>
                <div className="eyebrow">Gửi yêu cầu trao đổi</div>
                <h3>{targetItem?.title}</h3>
              </div>
              <button
                type="button"
                className="text-button"
                aria-label="Đóng hộp thoại"
                onClick={() => setOpen(false)}
              >
                ×
              </button>
            </div>

            {loadingOwn ? (
              <p role="status">Đang tải danh sách món đồ khả dụng của bạn...</p>
            ) : ownItems.length === 0 ? (
              <div className="propose-empty">
                <p>
                  Bạn chưa có món đồ nào ở trạng thái sẵn sàng trao đổi để gửi
                  đề xuất.
                </p>
                <a className="primary-btn" href={pageUrl("post-item")}>
                  + Đăng món đồ ngay
                </a>
              </div>
            ) : (
              <form className="propose-form" onSubmit={submitProposal}>
                <div className="field">
                  <label htmlFor={`offer-select-${targetItem?.itemId}`}>
                    Chọn món đồ bạn muốn đem đổi *
                  </label>
                  <select
                    id={`offer-select-${targetItem?.itemId}`}
                    value={selectedOfferId}
                    disabled={submitting || sentPending}
                    onChange={(event) => setSelectedOfferId(event.target.value)}
                    required
                  >
                    {ownItems.map((entry) => (
                      <option key={entry.itemId} value={entry.itemId}>
                        {entry.title} · {formatMoney(entry.estimatedValue)}
                      </option>
                    ))}
                  </select>
                </div>

                {statusMsg && <Notice message={statusMsg} error={isError} />}

                <div className="propose-modal-actions">
                  <button
                    type="button"
                    className="ghost-btn"
                    onClick={() => setOpen(false)}
                  >
                    Đóng
                  </button>
                  {!sentPending && (
                    <button
                      type="submit"
                      className="primary-btn"
                      disabled={submitting || !selectedOfferId}
                    >
                      {submitting ? "Đang gửi..." : "Gửi đề xuất (Pending)"}
                    </button>
                  )}
                </div>
              </form>
            )}
          </div>
        </div>
      )}
    </>
  );
}

// Hiển thị ảnh sản phẩm từ Cloudinary/server, fallback sang emoji khi chưa có hoặc ảnh lỗi.
function CardImage({ item, className = "" }) {
  const src = itemImageUrl(item);
  const [imgFailed, setImgFailed] = useState(false);

  useEffect(() => {
    setImgFailed(false);
  }, [src]);

  if (src && !imgFailed) {
    return (
      <img
        className={className || undefined}
        src={src}
        alt={item?.title || "Hình ảnh sản phẩm"}
        loading="lazy"
        onError={() => setImgFailed(true)}
      />
    );
  }

  return <span aria-hidden="true">{itemEmoji(item)}</span>;
}

// Hiển thị tóm tắt một món đồ trong danh sách, kèm trạng thái và thao tác tùy chọn.
function ItemCard({ item, categories = [], status, action }) {
  const category = categories.find(
    (entry) => Number(entry.categoryId) === Number(item.categoryId),
  );
  const location =
    [item.district, item.city].filter(Boolean).join(", ") ||
    "Chưa cập nhật khu vực";
  return (
    <article className="item-card">
      <div className="item-visual">
        <CardImage item={item} />
        <span className="condition">
          {category?.categoryName || `Danh mục ${item.categoryId ?? ""}`}
        </span>
      </div>
      <div className="item-body">
        <h3 className="item-title">{item.title}</h3>
        <p className="item-desc">{item.description}</p>
        <div className="item-meta">
          <span className="item-location" title={location}>
            📍 Địa điểm: {location}
          </span>
          <span className="item-value">{formatMoney(item.estimatedValue)}</span>
        </div>
        {status && status !== "AVAILABLE" ? (
          <span className="item-open">
            Trạng thái: {itemStatusLabel(status)}
          </span>
        ) : (
          <a
            className="item-open"
            href={`${pageUrl("product")}?id=${encodeURIComponent(item.itemId)}`}
          >
            <span>Xem chi tiết</span>
            <span aria-hidden="true">→</span>
          </a>
        )}
        <FavoriteButton itemId={item.itemId} />
        {action}
      </div>
    </article>
  );
}

// Hiển thị danh sách thẻ món đồ hoặc trạng thái danh sách rỗng.
function ItemGrid({ items, categories = [] }) {
  if (!items.length)
    return (
      <div className="empty">
        Chưa tìm thấy sản phẩm. Bạn thử đổi điều kiện tìm kiếm nhé.
      </div>
    );
  return (
    <div className="items-grid">
      {items.map((item) => (
        <ItemCard
          key={item.itemId}
          item={item}
          categories={categories}
          status={item.status}
        />
      ))}
    </div>
  );
}

// Cung cấp khung xương trong lúc tải danh mục.
function CategorySkeleton() {
  return (
    <div
      className="category-row skeleton-categories"
      role="status"
      aria-label="Đang tải danh mục"
    >
      {Array.from({ length: 5 }, (_, index) => (
        <span className="skeleton-category" key={index} aria-hidden="true" />
      ))}
    </div>
  );
}

// Cung cấp khung xương trong lúc tải danh sách sản phẩm.
function ItemGridSkeleton() {
  return (
    <div
      className="items-grid skeleton-grid"
      role="status"
      aria-label="Đang tải sản phẩm"
    >
      {Array.from({ length: 6 }, (_, index) => (
        <article
          className="item-card skeleton-card"
          key={index}
          aria-hidden="true"
        >
          <div className="skeleton-visual skeleton-shimmer" />
          <div className="item-body">
            <div className="skeleton-line skeleton-title skeleton-shimmer" />
            <div className="skeleton-line skeleton-description skeleton-shimmer" />
            <div className="skeleton-line skeleton-description short skeleton-shimmer" />
            <div className="skeleton-line skeleton-meta skeleton-shimmer" />
          </div>
        </article>
      ))}
    </div>
  );
}

// Cung cấp khung xương cho trang chi tiết sản phẩm.
function ProductSkeleton() {
  return (
    <article
      className="product-detail form-card product-skeleton"
      role="status"
      aria-label="Đang tải thông tin sản phẩm"
    >
      <div
        className="skeleton-product-image skeleton-shimmer"
        aria-hidden="true"
      />
      <div className="product-skeleton-copy" aria-hidden="true">
        <div className="skeleton-line skeleton-meta skeleton-shimmer" />
        <div className="skeleton-line skeleton-title skeleton-shimmer" />
        <div className="skeleton-line skeleton-price skeleton-shimmer" />
        <div className="skeleton-line skeleton-description skeleton-shimmer" />
        <div className="skeleton-line skeleton-description skeleton-shimmer" />
        <div className="skeleton-line skeleton-meta skeleton-shimmer" />
      </div>
    </article>
  );
}

// Hiển thị trang danh mục hoặc trang khám phá chung.
function CatalogPage({ categoryPage = false }) {
  const [items, setItems] = useState([]);
  const [categories, setCategories] = useState([]);
  const [isLoading, setIsLoading] = useState(true);
  const [query, setQuery] = useState("");
  const [message, setMessage] = useState("");
  const [isError, setIsError] = useState(false);
  const categoryParam = new URLSearchParams(location.search).get(
    categoryPage ? "id" : "category",
  );
  const selectedId = Number(categoryParam) || null;
  const [viewMode, setViewMode] = useState(categoryPage ? "list" : "map");
  const [activeCategoryId, setActiveCategoryId] = useState(selectedId);
  const [selectedMapItem, setSelectedMapItem] = useState(null);

  useEffect(() => {
    let active = true;
    Promise.all([request("/api/items"), request("/api/categories")])
      .then(([itemResponse, categoryResponse]) => {
        if (!active) return;
        const loadedItems = Array.isArray(itemResponse?.data)
          ? itemResponse.data
          : [];
        setItems(loadedItems);
        setCategories(
          categoriesFromItems(
            loadedItems,
            Array.isArray(categoryResponse?.data) ? categoryResponse.data : [],
          ),
        );
        setMessage("");
        setIsError(false);
        setIsLoading(false);
      })
      .catch((error) => {
        if (!active) return;
        setMessage(error.message);
        setIsError(true);
        setIsLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const effectiveCategoryId = categoryPage ? selectedId : activeCategoryId;
  const selected = categories.find(
    (item) => Number(item.categoryId) === effectiveCategoryId,
  );
  const filtered = items.filter(
    (item) =>
      (!effectiveCategoryId ||
        Number(item.categoryId) === effectiveCategoryId) &&
      `${item.title ?? ""} ${item.description ?? ""} ${item.district ?? ""} ${item.city ?? ""}`
        .toLocaleLowerCase("vi")
        .includes(query.trim().toLocaleLowerCase("vi")),
  );
  const choices = [{ categoryId: null, categoryName: "Tất cả" }, ...categories];
  const activeMapItem =
    selectedMapItem &&
    filtered.some(
      (item) => String(item.itemId) === String(selectedMapItem.itemId),
    )
      ? selectedMapItem
      : null;

  useEffect(() => {
    if (categoryPage)
      document.title = `${selected?.categoryName || "Danh mục sản phẩm"} · ${SITE_NAME}`;
  }, [categoryPage, selected]);

  if (categoryPage) {
    return (
      <main className="shell">
        <p style={{ marginTop: 28 }}>
          <a className="text-button" href={pageUrl("index")}>
            ← Tất cả sản phẩm
          </a>
        </p>
        <div className="section-heading">
          <div>
            <div className="eyebrow">Khám phá theo chủ đề</div>
            <h1 style={{ fontSize: "clamp(34px,5vw,52px)", letterSpacing: -2 }}>
              {selected?.categoryName ||
                (isLoading
                  ? "Danh mục sản phẩm"
                  : selectedId
                    ? "Danh mục không tồn tại"
                    : "Danh mục sản phẩm")}
            </h1>
          </div>
          <input
            className="search"
            type="search"
            placeholder="Tìm theo tên, thành phố..."
            aria-label="Tìm sản phẩm trong danh mục"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
          />
        </div>
        <div className="category-heading">
          <h3>Các danh mục khác</h3>
        </div>
        {isLoading ? (
          <CategorySkeleton />
        ) : (
          <CategoryLinks
            categories={choices}
            items={items}
            selectedId={selectedId}
          />
        )}
        {isLoading ? (
          <ItemGridSkeleton />
        ) : (
          <ItemGrid items={filtered} categories={categories} />
        )}
        <Notice message={message} error={isError} />
      </main>
    );
  }

  return (
    <main className="shell">
      <section id="catalog" style={{ marginTop: 20 }}>
        <div className="section-heading">
          <div>
            <div className="eyebrow">Khám phá quanh bạn</div>
            <h2>Bản đồ vật phẩm trao đổi ({filtered.length})</h2>
          </div>
          <div className="map-toolbar">
            <input
              className="search"
              type="search"
              placeholder="Tìm theo tên, quận, thành phố..."
              aria-label="Tìm sản phẩm"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
            />
            <button
              type="button"
              className="ghost-btn"
              onClick={() =>
                setViewMode((mode) => (mode === "map" ? "list" : "map"))
              }
            >
              {viewMode === "map" ? "☰ Xem dạng danh sách" : "🗺 Xem bản đồ"}
            </button>
          </div>
        </div>

        {isLoading ? (
          <CategorySkeleton />
        ) : (
          <div className="category-row" aria-label="Lọc theo danh mục">
            {choices.map((category) => {
              const count =
                category.categoryId === null
                  ? items.length
                  : items.filter(
                      (item) =>
                        Number(item.categoryId) === Number(category.categoryId),
                    ).length;
              const isActive =
                (category.categoryId === null && activeCategoryId === null) ||
                Number(category.categoryId) === activeCategoryId;
              return (
                <button
                  key={category.categoryId ?? "all"}
                  type="button"
                  className={`category-chip${isActive ? " active" : ""}`}
                  onClick={() => {
                    setActiveCategoryId(category.categoryId);
                    setSelectedMapItem(null);
                  }}
                >
                  <span className="category-icon">
                    {category.categoryId === null
                      ? "✨"
                      : categoryEmoji(category)}
                  </span>
                  <span>{category.categoryName}</span>
                  <span className="category-count">{count}</span>
                </button>
              );
            })}
          </div>
        )}

        {isLoading ? (
          <ItemGridSkeleton />
        ) : viewMode === "map" ? (
          <ItemsExplorerMap
            items={filtered}
            categories={categories}
            selectedItem={activeMapItem}
            onSelectItem={setSelectedMapItem}
            renderFavorite={(itemId) => <FavoriteButton itemId={itemId} />}
            renderPropose={(item) => (
              <ProposeExchangeButton
                targetItem={item}
                buttonClass="ghost-btn"
                label="Đề xuất đổi"
              />
            )}
          />
        ) : (
          <ItemGrid items={filtered} categories={categories} />
        )}
        <Notice message={message} error={isError} />
      </section>
    </main>
  );
}

// Render các liên kết danh mục kèm số lượng món đồ.
function CategoryLinks({ categories, items, selectedId }) {
  return (
    <div className="category-row" aria-label="Danh mục sản phẩm">
      {categories.map((category) => {
        const count =
          category.categoryId === null
            ? items.length
            : items.filter(
                (item) =>
                  Number(item.categoryId) === Number(category.categoryId),
              ).length;
        const href =
          category.categoryId === null
            ? pageUrl("index")
            : `${pageUrl("category")}?id=${encodeURIComponent(category.categoryId)}`;
        return (
          <a
            key={category.categoryId ?? "all"}
            className={`category-chip${Number(category.categoryId) === selectedId && category.categoryId !== null ? " active" : ""}`}
            href={href}
          >
            <span className="category-icon">
              {category.categoryId === null ? "✨" : categoryEmoji(category)}
            </span>
            <span>{category.categoryName}</span>
            <span className="category-count">{count}</span>
          </a>
        );
      })}
    </div>
  );
}

// Hiển thị chi tiết món đồ được chọn từ tham số URL.
function ProductPage() {
  const id = new URLSearchParams(location.search).get("id");
  const [item, setItem] = useState(null);
  const [categories, setCategories] = useState([]);
  const [message, setMessage] = useState("");
  const [expandedDesc, setExpandedDesc] = useState(false);

  useEffect(() => {
    let active = true;
    setExpandedDesc(false);
    if (!id) {
      setMessage("Không tìm thấy mã sản phẩm.");
      return () => {
        active = false;
      };
    }
    Promise.all([
      request(`/api/items/${encodeURIComponent(id)}`).catch(() =>
        request("/api/items"),
      ),
      request("/api/categories"),
    ])
      .then(([itemResponse, categoryResponse]) => {
        if (!active) return;
        const payload = itemResponse?.data;
        const itemsList = Array.isArray(payload)
          ? payload
          : payload
            ? [payload]
            : [];
        const selectedItem = Array.isArray(payload)
          ? payload.find((candidate) => String(candidate.itemId) === String(id))
          : payload;
        setCategories(
          categoriesFromItems(
            itemsList,
            Array.isArray(categoryResponse?.data) ? categoryResponse.data : [],
          ),
        );
        if (!selectedItem) {
          setMessage(
            "Không tìm thấy sản phẩm hoặc sản phẩm không còn khả dụng.",
          );
          return;
        }
        setItem(selectedItem);
        document.title = `${selectedItem.title} · ${SITE_NAME}`;
      })
      .catch((error) => {
        if (active) setMessage(error.message);
      });
    return () => {
      active = false;
    };
  }, [id]);

  const categoryName =
    categories.find(
      (category) => Number(category.categoryId) === Number(item?.categoryId),
    )?.categoryName || `Danh mục ${item?.categoryId ?? ""}`;

  const descriptionText = item?.description || "Chưa có mô tả.";
  const isLongDescription =
    descriptionText.length > 220 || descriptionText.split("\n").length > 4;

  return (
    <main className="shell">
      <p style={{ marginTop: 28 }}>
        <a className="text-button" href={pageUrl("index")}>
          ← Quay lại khám phá
        </a>
      </p>
      {message && <Notice message={message} error />}
      {!item && !message && <ProductSkeleton />}
      {item && (
        <article className="product-detail form-card">
          <div className="product-detail-visual">
            <CardImage item={item} className="product-photo" />
          </div>
          <div>
            <div className="eyebrow">{categoryName}</div>
            <h2>{item.title}</h2>
            <div className="detail-price">
              {formatMoney(item.estimatedValue)}
            </div>
            <div className="detail-tags">
              <span className="detail-tag">
                {conditionLabel(item.conditionStatus)}
              </span>
              <span className="detail-tag">{tradeLabel(item.tradeMethod)}</span>
            </div>
            <h3>Mô tả sản phẩm</h3>
            <p
              className={`detail-description${!expandedDesc && isLongDescription ? " clamped product-desc-clamped" : ""}`}
            >
              {descriptionText}
            </p>
            {isLongDescription && (
              <button
                type="button"
                className="text-button description-toggle"
                onClick={() => setExpandedDesc((prev) => !prev)}
              >
                {expandedDesc ? "Thu gọn ↑" : "Xem thêm ↓"}
              </button>
            )}
            <div className="detail-list">
              {item.brand && <div>🏷️ Thương hiệu: {item.brand}</div>}
              <div>
                📍 Khu vực:{" "}
                {[item.district, item.city].filter(Boolean).join(", ") ||
                  "Chưa cập nhật"}
              </div>
              {item.createdAt && (
                <div>
                  🗓️ Ngày đăng:{" "}
                  {new Date(item.createdAt).toLocaleDateString("vi-VN")}
                </div>
              )}
              {item.viewCount != null && (
                <div>👁️ Lượt xem: {item.viewCount}</div>
              )}
            </div>
            {item.exchangePreference && (
              <div className="detail-trade">
                <strong>Mong muốn trao đổi</strong>
                <br />
                {item.exchangePreference}
              </div>
            )}
            <div className="detail-actions">
              <ProposeExchangeButton
                targetItem={item}
                buttonClass="primary-btn"
                label="Đề xuất trao đổi"
              />
              <FavoriteButton itemId={item.itemId} />
            </div>
          </div>
        </article>
      )}
    </main>
  );
}

// Hiển thị tóm tắt một sản phẩm trong bước xác nhận trao đổi.
function ConfirmationProductCard({ item, heading }) {
  return (
    <article className="confirmation-item">
      <div className="confirmation-item-header">
        <span className="confirmation-item-visual" aria-hidden="true">
          {itemEmoji(item)}
        </span>
        <div>
          <div className="eyebrow">{heading}</div>
          <h3>{item.title || "Sản phẩm"}</h3>
        </div>
      </div>
      <div className="detail-price">{formatMoney(item.estimatedValue)}</div>
      <div className="detail-tags">
        <span className="detail-tag">
          Danh mục {item.categoryId ?? "Chưa cập nhật"}
        </span>
        <span className="detail-tag">
          {conditionLabel(item.conditionStatus)}
        </span>
        <span className="detail-tag">{tradeLabel(item.tradeMethod)}</span>
      </div>
      <p className="detail-description">
        {item.description || "Chưa có mô tả."}
      </p>
      <div className="detail-list">
        {item.brand && <div>🏷️ Thương hiệu: {item.brand}</div>}
        <div>
          🔒 Điểm hẹn chi tiết sẽ được hai bên chia sẻ trong khung chat sau khi
          yêu cầu được chấp nhận.
        </div>
        <div>
          📌 Khu vực:{" "}
          {[item.district, item.city].filter(Boolean).join(", ") ||
            "Chưa cập nhật"}
        </div>
        {item.exchangePreference && (
          <div>🔄 Mong muốn trao đổi: {item.exchangePreference}</div>
        )}
      </div>
    </article>
  );
}

// Đọc lựa chọn trao đổi đã lưu và gửi yêu cầu trao đổi tới máy chủ.
function ExchangeConfirmationPage() {
  // Lưu lựa chọn hai món, trạng thái gửi và kết quả yêu cầu trao đổi.
  const [selection, setSelection] = useState(null);
  const [error, setError] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [success, setSuccess] = useState(null);

  useEffect(() => {
    try {
      const savedSelection = JSON.parse(
        sessionStorage.getItem(exchangeConfirmationStorageKey) || "null",
      );
      if (!savedSelection?.ownedItem || !savedSelection?.matchItem) {
        setError(
          "Không tìm thấy thông tin xác nhận. Hãy quay lại và chọn món đồ phù hợp.",
        );
        return;
      }
      setSelection(savedSelection);
    } catch {
      setError(
        "Không đọc được thông tin xác nhận. Hãy quay lại và chọn món đồ phù hợp.",
      );
    }
  }, []);

  // Gửi yêu cầu trao đổi từ cặp món đã xác nhận.
  async function sendRequest() {
    if (!selection || submitting) return;
    setSubmitting(true);
    setError("");
    try {
      const result = await request("/api/deals", {
        method: "POST",
        body: JSON.stringify({
          offeredItemId: Number(selection.ownedItem.itemId),
          requestedItemId: Number(selection.matchItem.itemId),
        }),
      });
      setSuccess(result?.data || result);
    } catch (requestError) {
      setError(requestError.message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="shell">
      <section className="form-card exchange-confirmation">
        <div className="eyebrow">Xác nhận lựa chọn</div>
        <h2>Thông tin trao đổi</h2>
        <p className="form-intro">
          Kiểm tra thông tin hai sản phẩm và địa chỉ trước khi tiếp tục.
        </p>
        {error ? (
          <>
            <Notice message={error} error />
            <a className="primary-btn" href={pageUrl("matches")}>
              Quay lại tìm món
            </a>
          </>
        ) : !selection ? (
          <div className="empty">Đang tải thông tin xác nhận...</div>
        ) : (
          <>
            <div className="confirmation-grid">
              <ConfirmationProductCard
                item={selection.ownedItem}
                heading="Món đồ của bạn"
              />
              <ConfirmationProductCard
                item={selection.matchItem}
                heading="Món đồ bạn đã chọn"
              />
            </div>
            {success ? (
              <Notice
                message={
                  success.status === "ACCEPTED"
                    ? "Yêu cầu đã được chấp nhận. Bạn có thể mở cuộc trò chuyện."
                    : "Yêu cầu trao đổi đã được gửi và đang chờ phản hồi."
                }
              />
            ) : (
              <Notice message="Sau khi xác nhận, yêu cầu trao đổi sẽ được gửi và lưu trên máy chủ." />
            )}
            <div className="form-footer">
              {success?.conversationId != null ? (
                <a
                  className="primary-btn"
                  href={`${pageUrl("messages")}?conversationId=${encodeURIComponent(success.conversationId)}`}
                >
                  Mở cuộc trò chuyện
                </a>
              ) : (
                <button
                  className="primary-btn"
                  type="button"
                  disabled={submitting}
                  onClick={sendRequest}
                >
                  {submitting ? "Đang gửi..." : "Gửi yêu cầu trao đổi"}
                </button>
              )}
              <a
                className="ghost-btn"
                href={pageUrl(
                  "matches",
                  `?itemId=${encodeURIComponent(selection.ownedItem.itemId)}`,
                )}
              >
                Quay lại kết quả
              </a>
            </div>
          </>
        )}
      </section>
    </main>
  );
}

// Quản lý đăng nhập, đăng ký và đặt lại mật khẩu.
function AccountPage() {
  const [mode, setMode] = useState("login");
  const [message, setMessage] = useState("");
  const [isError, setIsError] = useState(false);
  const [showForgot, setShowForgot] = useState(false);
  const [resetEmail, setResetEmail] = useState("");
  // Cập nhật đồng thời nội dung và mức độ lỗi của thông báo tài khoản.
  function notify(text, error = false) {
    setMessage(text);
    setIsError(error);
  }
  // Gửi form đăng nhập hoặc đăng ký theo chế độ hiện tại.
  async function submitAuth(event) {
    event.preventDefault();
    notify("");
    const form = event.currentTarget;
    const values = formValues(form);
    try {
      const result = await request(
        `/api/auth/${mode === "register" ? "register" : "login"}`,
        {
          method: "POST",
          body: JSON.stringify(values),
        },
      );
      if (mode === "register") {
        notify(
          result?.message || "Tạo tài khoản thành công. Bạn hãy đăng nhập.",
        );
        form.reset();
        setMode("login");
        return;
      }
      if (typeof result?.data !== "string" || !result.data)
        throw new Error("Máy chủ chưa trả về mã đăng nhập hợp lệ.");
      localStorage.setItem(TOKEN_KEY, result.data);
      localStorage.removeItem(PROFILE_KEY);
      window.location.href = pageUrl("index");
    } catch (error) {
      if (error.status === 401 || error.status === 403) {
        clearSession();
      }
      notify(error.message, true);
    }
  }
  // Gửi email yêu cầu mã đặt lại mật khẩu.
  async function submitForgot(event) {
    event.preventDefault();
    notify("");
    const values = formValues(event.currentTarget);
    try {
      const result = await request("/api/auth/forgot-password", {
        method: "POST",
        body: JSON.stringify({ email: values.email }),
      });
      setResetEmail(values.email.trim());
      notify(
        result?.message ||
          result?.data ||
          "Nếu email tồn tại, hướng dẫn đặt lại mật khẩu đã được gửi.",
      );
    } catch (error) {
      notify(error.message, true);
    }
  }
  // Gửi lại mã đặt lại mật khẩu cho email đã nhập.
  async function resendResetCode() {
    if (!resetEmail) return;
    notify("");
    try {
      await request("/api/auth/forgot-password", {
        method: "POST",
        body: JSON.stringify({ email: resetEmail }),
      });
      notify(
        "Yêu cầu gửi mã đã được tiếp nhận. Hãy kiểm tra Hộp thư đến và Spam.",
      );
    } catch (error) {
      notify(error.message, true);
    }
  }
  // Kiểm tra và gửi form đặt lại mật khẩu.
  async function submitReset(event) {
    event.preventDefault();
    notify("");
    const values = formValues(event.currentTarget);
    if (values.newPassword !== values.confirmPassword) {
      notify("Mật khẩu nhập lại không khớp.", true);
      return;
    }
    try {
      const result = await request("/api/auth/reset-password", {
        method: "POST",
        body: JSON.stringify({
          email: resetEmail,
          code: values.code,
          newPassword: values.newPassword,
          confirmPassword: values.confirmPassword,
        }),
      });
      notify(result?.message || result?.data || "Đặt lại mật khẩu thành công.");
      setResetEmail("");
      setShowForgot(false);
      setMode("login");
    } catch (error) {
      notify(error.message, true);
    }
  }
  const registering = mode === "register";
  return (
    <main className="shell">
      <section className="form-card" style={{ maxWidth: 480 }}>
        <div className="eyebrow">Chào mừng bạn</div>
        <h2>
          {resetEmail
            ? "Đặt mật khẩu mới"
            : showForgot
              ? "Quên mật khẩu"
              : registering
                ? "Tạo tài khoản"
                : "Đăng nhập"}
        </h2>
        {!resetEmail && !showForgot && (
          <>
            <p className="form-intro">
              Đăng nhập để chia sẻ món đồ và tìm những món phù hợp.
            </p>
            <div className="auth-tabs">
              <button
                type="button"
                className={`auth-tab${!registering ? " active" : ""}`}
                onClick={() => {
                  setMode("login");
                  notify("");
                }}
              >
                Đăng nhập
              </button>
              <button
                type="button"
                className={`auth-tab${registering ? " active" : ""}`}
                onClick={() => {
                  setMode("register");
                  notify("");
                }}
              >
                Tạo tài khoản
              </button>
            </div>
            <form className="auth-form" onSubmit={submitAuth}>
              {registering && (
                <>
                  <div className="field">
                    <label htmlFor="fullName">Họ và tên</label>
                    <input
                      id="fullName"
                      name="fullName"
                      required
                      autoComplete="name"
                    />
                  </div>
                  <div className="field">
                    <label htmlFor="email">Email</label>
                    <input
                      id="email"
                      name="email"
                      type="email"
                      required
                      autoComplete="email"
                    />
                  </div>
                </>
              )}
              <div className="field">
                <label htmlFor="username">Tên đăng nhập</label>
                <input
                  id="username"
                  name="username"
                  required
                  minLength="3"
                  maxLength="50"
                  placeholder="Nhập username"
                  autoComplete="username"
                />
              </div>
              <div className="field">
                <label htmlFor="password">Mật khẩu</label>
                <input
                  id="password"
                  name="password"
                  type="password"
                  required
                  minLength="6"
                  autoComplete={
                    registering ? "new-password" : "current-password"
                  }
                />
              </div>
              <button className="primary-btn" type="submit">
                {registering ? "Tạo tài khoản" : "Đăng nhập"}
              </button>
              {!registering && (
                <button
                  className="text-button"
                  type="button"
                  onClick={() => {
                    setShowForgot(true);
                    notify("");
                  }}
                >
                  Quên mật khẩu?
                </button>
              )}
              <ToastNotice message={message} error={isError} />
            </form>
          </>
        )}
        {showForgot && !resetEmail && (
          <form className="auth-form" onSubmit={submitForgot}>
            <p className="form-intro">
              Nhập email đã đăng ký để nhận mã đặt lại mật khẩu.
            </p>
            <div className="field">
              <label htmlFor="forgotEmail">Email</label>
              <input
                id="forgotEmail"
                name="email"
                type="email"
                required
                autoComplete="email"
              />
            </div>
            <button className="primary-btn" type="submit">
              Gửi mã xác nhận
            </button>
            <button
              className="text-button"
              type="button"
              onClick={() => {
                setShowForgot(false);
                notify("");
              }}
            >
              Quay lại đăng nhập
            </button>
            <ToastNotice message={message} error={isError} />
          </form>
        )}
        {resetEmail && (
          <form className="auth-form" onSubmit={submitReset}>
            <p className="form-intro">
              Nhập mã 6 số trong email và đặt mật khẩu mới.
            </p>
            <div className="field">
              <label htmlFor="resetCode">Mã xác nhận</label>
              <input
                id="resetCode"
                name="code"
                required
                inputMode="numeric"
                pattern="[0-9]{6}"
                maxLength="6"
                autoComplete="one-time-code"
                placeholder="Nhập mã 6 số"
              />
            </div>
            <div className="field">
              <label htmlFor="newPassword">Mật khẩu mới</label>
              <input
                id="newPassword"
                name="newPassword"
                type="password"
                required
                minLength="8"
                autoComplete="new-password"
              />
            </div>
            <div className="field">
              <label htmlFor="confirmPassword">Nhập lại mật khẩu mới</label>
              <input
                id="confirmPassword"
                name="confirmPassword"
                type="password"
                required
                minLength="8"
                autoComplete="new-password"
              />
            </div>
            <button className="primary-btn" type="submit">
              Cập nhật mật khẩu
            </button>
            <button
              className="text-button"
              type="button"
              onClick={resendResetCode}
            >
              Gửi lại mã
            </button>
            <ToastNotice message={message} error={isError} />
          </form>
        )}
      </section>
    </main>
  );
}

// Khuyến khích đăng nhập khi trang cần xác thực.
function LoginPrompt({ title, description, next }) {
  return (
    <section className="form-card" style={{ maxWidth: 560 }}>
      <div className="eyebrow">Cần đăng nhập</div>
      <h2>{title}</h2>
      <p className="form-intro">{description}</p>
      <div className="hero-buttons">
        <a className="primary-btn" href={`${pageUrl("account")}?next=${next}`}>
          Đăng nhập
        </a>
        <a className="ghost-btn" href={`${pageUrl("account")}?next=${next}`}>
          Tạo tài khoản
        </a>
      </div>
    </section>
  );
}

// Tạo món đồ mới hoặc tải dữ liệu để chỉnh sửa món đã đăng.
function PostPage() {
  const { loggedIn, profile } = useSession();
  const editingItemId = new URLSearchParams(location.search).get("editId");
  const [categories, setCategories] = useState([]);
  const [isLoadingCategories, setIsLoadingCategories] = useState(true);
  const [editingItem, setEditingItem] = useState(null);
  const [isLoadingEdit, setIsLoadingEdit] = useState(Boolean(editingItemId));
  const [message, setMessage] = useState("");
  const [isError, setIsError] = useState(false);
  const [postedItemId, setPostedItemId] = useState("");
  const [imageFile, setImageFile] = useState(null);
  const [imagePreview, setImagePreview] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [coords, setCoords] = useState({ latitude: null, longitude: null });
  const [cityValue, setCityValue] = useState("");
  const [districtValue, setDistrictValue] = useState("");
  const [addressValue, setAddressValue] = useState("");
  const [cityOptions, setCityOptions] = useState([]);
  const previewSrc = imagePreview || itemImageUrl(editingItem);

  useEffect(() => {
    if (!imageFile) {
      setImagePreview("");
      return undefined;
    }
    const previewUrl = URL.createObjectURL(imageFile);
    setImagePreview(previewUrl);
    return () => URL.revokeObjectURL(previewUrl);
  }, [imageFile]);

  useEffect(() => {
    if (!loggedIn) return undefined;
    let active = true;
    setIsLoadingCategories(true);
    request("/api/categories")
      .then((result) => {
        if (!active) return;
        const availableCategories = categoriesFromItems(
          [],
          Array.isArray(result?.data) ? result.data : [],
        );
        setCategories(availableCategories);
        setMessage(
          availableCategories.length
            ? ""
            : "Chưa có danh mục từ sản phẩm hiện có; chưa thể đăng sản phẩm.",
        );
        setIsError(!availableCategories.length);
      })
      .catch((error) => {
        if (!active) return;
        setMessage(error.message);
        setIsError(true);
      })
      .finally(() => {
        if (active) setIsLoadingCategories(false);
      });
    return () => {
      active = false;
    };
  }, [loggedIn]);

  useEffect(() => {
    if (!loggedIn) return undefined;
    const controller = new AbortController();
    let active = true;
    fetchCityLocations(controller.signal)
      .then((locations) => {
        if (active) setCityOptions(locations);
      })
      .catch(() => {});
    return () => {
      active = false;
      controller.abort();
    };
  }, [loggedIn]);

  useEffect(() => {
    if (!loggedIn || !editingItemId) return undefined;
    let active = true;
    setIsLoadingEdit(true);
    request("/api/items/mine")
      .then((result) => {
        const ownedItem = (Array.isArray(result?.data) ? result.data : []).find(
          (item) => String(item.itemId) === String(editingItemId),
        );
        if (!ownedItem) {
          throw new Error("Không tìm thấy bài đăng có thể chỉnh sửa.");
        }
        if (active) {
          setEditingItem(ownedItem);
          setCityValue(ownedItem.city || "");
          setDistrictValue(ownedItem.district || "");
          setAddressValue(ownedItem.address || "");
          setCoords({
            latitude: ownedItem.latitude ?? null,
            longitude: ownedItem.longitude ?? null,
          });
        }
      })
      .catch((error) => {
        if (active) {
          setMessage(error.message);
          setIsError(true);
        }
      })
      .finally(() => {
        if (active) setIsLoadingEdit(false);
      });
    return () => {
      active = false;
    };
  }, [loggedIn, editingItemId]);

  function chooseImage(event) {
    const file = event.target.files?.[0];
    if (!file) return;
    const allowedTypes = ["image/jpeg", "image/png", "image/gif", "image/webp"];
    if (!allowedTypes.includes(file.type)) {
      setImageFile(null);
      setMessage("Chỉ chấp nhận ảnh JPEG, PNG, GIF hoặc WebP.");
      setIsError(true);
      event.target.value = "";
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      setImageFile(null);
      setMessage("Ảnh không được vượt quá 5 MB.");
      setIsError(true);
      event.target.value = "";
      return;
    }
    setImageFile(file);
    setMessage("");
    setIsError(false);
  }

  async function submit(event) {
    event.preventDefault();
    if (isSubmitting) return;
    setIsSubmitting(true);
    setPostedItemId("");
    setMessage("");
    setIsError(false);
    const form = event.currentTarget;
    const values = formValues(form);
    values.categoryId = Number(values.categoryId);
    values.estimatedValue = Number(values.estimatedValue);
    values.city = cityValue.trim();
    values.district = districtValue.trim() || null;
    values.address = addressValue.trim() || null;
    values.latitude = coords.latitude;
    values.longitude = coords.longitude;
    values.preferredCategoryId = values.preferredCategoryId
      ? Number(values.preferredCategoryId)
      : null;
    for (const key of ["brand", "exchangePreference", "address", "district"])
      if (!values[key]) values[key] = null;
    try {
      const result = await request(
        editingItemId
          ? `/api/items/${encodeURIComponent(editingItemId)}`
          : "/api/items",
        {
          method: editingItemId ? "PUT" : "POST",
          body: JSON.stringify(values),
        },
      );
      if (result?.data?.userId != null && profile?.username) {
        localStorage.setItem(
          ownerIdStorageKey(profile.username),
          String(result.data.userId),
        );
      }
      const createdItemId = result?.data?.itemId ?? editingItemId;
      setPostedItemId(createdItemId != null ? String(createdItemId) : "");
      setMessage(
        editingItemId
          ? "Đã cập nhật bài đăng."
          : "Sản phẩm đã đăng thành công!",
      );
      setIsError(false);
      if (imageFile && createdItemId != null) {
        try {
          const formData = new FormData();
          formData.append("file", imageFile);
          await request(
            `/api/items/${encodeURIComponent(createdItemId)}/images`,
            {
              method: "POST",
              body: formData,
            },
          );
        } catch (imageError) {
          setMessage(
            `Bài đăng đã lưu nhưng ảnh chưa tải lên được: ${imageError.message}`,
          );
          setIsError(true);
        }
      }
      if (!editingItemId) {
        form.reset();
        setCityValue("");
        setDistrictValue("");
        setAddressValue("");
        setCoords({ latitude: null, longitude: null });
      }
      setImageFile(null);
    } catch (error) {
      setPostedItemId("");
      setMessage(error.message);
      setIsError(true);
    } finally {
      setIsSubmitting(false);
    }
  }

  const districtOptions = districtsForCity(cityOptions, cityValue);

  return (
    <main className="shell">
      {!loggedIn ? (
        <LoginPrompt
          title="Đăng nhập để đăng sản phẩm"
          description="Sau khi đăng nhập hoặc tạo tài khoản, bạn sẽ được đưa trở lại biểu mẫu đăng sản phẩm."
          next="post-item.html"
        />
      ) : editingItemId && (isLoadingEdit || isLoadingCategories) ? (
        <p className="form-card" role="status">
          Đang tải bài đăng...
        </p>
      ) : editingItemId && !editingItem ? (
        <section className="form-card">
          <ToastNotice message={message} error={isError} />
          <a className="ghost-btn" href={pageUrl("profile")}>
            Quay lại trang cá nhân
          </a>
        </section>
      ) : (
        <form
          className="form-card"
          key={editingItem?.itemId || "new-item"}
          onSubmit={submit}
        >
          <div className="eyebrow">Chia sẻ món đồ</div>
          <h2>
            {editingItemId ? "Chỉnh sửa bài đăng" : "Đăng sản phẩm của bạn"}
          </h2>
          <p className="form-intro">
            Mô tả rõ tình trạng và điều bạn muốn nhận lại để mọi người dễ tìm
            thấy sản phẩm.
          </p>
          <div className="form-grid">
            <div className="field full">
              <span className="field-label">Ảnh thực tế sản phẩm</span>
              <div className="image-picker">
                {previewSrc ? (
                  <img
                    className="image-preview"
                    src={previewSrc}
                    alt="Ảnh sản phẩm xem trước"
                  />
                ) : (
                  <div className="image-placeholder" aria-hidden="true">
                    📷
                  </div>
                )}
                <div className="image-picker-content">
                  <strong>
                    {imageFile ? imageFile.name : "Thêm ảnh sản phẩm"}
                  </strong>
                  <span>Chọn ảnh rõ nét, định dạng ảnh, tối đa 5 MB.</span>
                  <input
                    id="itemImage"
                    className="image-file-input"
                    type="file"
                    accept="image/jpeg,image/png,image/gif,image/webp"
                    onClick={() => {
                      setMessage("");
                      setIsError(false);
                    }}
                    onChange={chooseImage}
                  />
                  <label
                    className="ghost-btn image-select-button"
                    htmlFor="itemImage"
                  >
                    Chọn ảnh
                  </label>
                </div>
              </div>
              <span className="field-hint">
                Ảnh mới sẽ được tải lên khi bạn lưu bài đăng.
              </span>
            </div>
            <div className="field full">
              <label htmlFor="itemTitle">Tên sản phẩm *</label>
              <input
                id="itemTitle"
                name="title"
                required
                maxLength="200"
                placeholder="Ví dụ: Bàn phím cơ Keychron K2"
                defaultValue={editingItem?.title || ""}
              />
            </div>
            <div className="field">
              <label htmlFor="categoryId">Danh mục *</label>
              <select
                id="categoryId"
                name="categoryId"
                required
                disabled={!categories.length}
                defaultValue={editingItem?.categoryId || ""}
              >
                <option value="">Chọn danh mục</option>
                {categories.map((category) => (
                  <option key={category.categoryId} value={category.categoryId}>
                    {category.categoryName}
                  </option>
                ))}
              </select>
            </div>
            <div className="field">
              <label htmlFor="brand">Thương hiệu</label>
              <input
                id="brand"
                name="brand"
                maxLength="100"
                placeholder="Ví dụ: Sony"
                defaultValue={editingItem?.brand || ""}
              />
            </div>
            <div className="field">
              <label htmlFor="conditionStatus">Tình trạng</label>
              <select
                id="conditionStatus"
                name="conditionStatus"
                defaultValue={editingItem?.conditionStatus || "USED_GOOD"}
              >
                <option value="LIKE_NEW">Như mới</option>
                <option value="USED_GOOD">Đã qua sử dụng - tốt</option>
                <option value="USED">Đã qua sử dụng</option>
              </select>
            </div>
            <div className="field">
              <label htmlFor="estimatedValue">Giá trị ước tính (vnd) *</label>
              <input
                id="estimatedValue"
                name="estimatedValue"
                type="number"
                min="0"
                step="1000"
                required
                placeholder="1200000"
                defaultValue={editingItem?.estimatedValue || ""}
              />
            </div>
            <div className="field">
              <label htmlFor="tradeMethod">Cách trao đổi</label>
              <select
                id="tradeMethod"
                name="tradeMethod"
                defaultValue={editingItem?.tradeMethod || "BOTH"}
              >
                <option value="BOTH">Trao đổi hoặc bán</option>
                <option value="EXCHANGE">Chỉ trao đổi</option>
                <option value="SELL">Bán</option>
              </select>
            </div>
            <div className="field">
              <label htmlFor="postCity">Thành phố *</label>
              <input
                id="postCity"
                name="city"
                list="post-city-options"
                required
                maxLength={100}
                placeholder="Hồ Chí Minh"
                value={cityValue}
                onChange={(event) => {
                  const nextCity = event.target.value;
                  if (
                    normalizeLocationName(nextCity) !==
                    normalizeLocationName(cityValue)
                  ) {
                    setDistrictValue("");
                  }
                  setCityValue(nextCity);
                }}
              />
              <datalist id="post-city-options">
                {cityOptions.map((city) => (
                  <option key={city.name} value={city.name} />
                ))}
              </datalist>
            </div>
            <div className="field">
              <label htmlFor="postDistrict">Quận / huyện</label>
              <input
                id="postDistrict"
                name="district"
                list="post-district-options"
                maxLength={100}
                placeholder="Quận 1"
                value={districtValue}
                onChange={(event) => setDistrictValue(event.target.value)}
              />
              <datalist id="post-district-options">
                {districtOptions.map((district) => (
                  <option key={district} value={district} />
                ))}
              </datalist>
            </div>
            <div className="field">
              <label htmlFor="address">Địa chỉ (không bắt buộc)</label>
              <input
                id="address"
                name="address"
                maxLength={255}
                placeholder="Số nhà, tên đường hoặc điểm công cộng"
                value={addressValue}
                onChange={(event) => setAddressValue(event.target.value)}
              />
            </div>
            <div className="field full">
              <span className="field-label">
                Vị trí trên bản đồ (không bắt buộc)
              </span>
              <LocationPickerMap
                latitude={coords.latitude}
                longitude={coords.longitude}
                city={cityValue}
                district={districtValue}
                address={addressValue}
                onChange={(lat, lng) =>
                  setCoords({ latitude: lat, longitude: lng })
                }
              />
              <span className="field-hint">
                Bản đồ tự di chuyển và giới hạn ghim trong khu vực Thành phố /
                Quận đã chọn. Bản đồ công khai sẽ tự làm mờ vị trí ~600m để bảo
                vệ quyền riêng tư.
              </span>
            </div>
            <div className="field full">
              <label htmlFor="description">Mô tả chi tiết *</label>
              <textarea
                id="description"
                name="description"
                required
                placeholder="Món đồ còn tốt, phụ kiện đi kèm..."
                defaultValue={editingItem?.description || ""}
              />
            </div>
            <div className="field full">
              <label htmlFor="exchangePreference">Bạn muốn đổi lấy gì?</label>
              <textarea
                id="exchangePreference"
                name="exchangePreference"
                placeholder="Ví dụ: Muốn đổi sang tai nghe chụp tai"
                defaultValue={editingItem?.exchangePreference || ""}
              />
            </div>
            <div className="field full">
              <label htmlFor="preferredCategoryId">
                Danh mục món đồ bạn muốn nhận (nếu có)
              </label>
              <select
                id="preferredCategoryId"
                name="preferredCategoryId"
                defaultValue={editingItem?.preferredCategoryId || ""}
              >
                <option value="">Không giới hạn theo danh mục</option>
                {categories.map((category) => (
                  <option key={category.categoryId} value={category.categoryId}>
                    {category.categoryName}
                  </option>
                ))}
              </select>
            </div>
          </div>
          <div className="form-footer">
            <button
              className="primary-btn"
              type="submit"
              disabled={!categories.length || isSubmitting}
            >
              {isSubmitting
                ? imageFile
                  ? "Đang tải ảnh lên..."
                  : "Đang lưu..."
                : editingItemId
                  ? "Lưu thay đổi"
                  : "Đăng sản phẩm"}
            </button>
          </div>
          <ToastNotice message={message} error={isError} />
          {postedItemId && (
            <div className="form-footer">
              <a
                className="primary-btn"
                href={pageUrl(
                  "product",
                  `?id=${encodeURIComponent(postedItemId)}`,
                )}
              >
                {editingItemId ? "Xem bài đăng" : "Xem sản phẩm vừa đăng"}
              </a>
            </div>
          )}
        </form>
      )}
    </main>
  );
}

// Tìm các món có thể trao đổi dựa trên món sở hữu, từ khóa và khu vực.
function MatchesPage() {
  const { loggedIn } = useSession();
  // Quản lý món của người dùng, kết quả ứng viên và tiêu chí lọc tìm kiếm.
  const [ownItems, setOwnItems] = useState([]);
  const [categories, setCategories] = useState([]);
  const [candidates, setCandidates] = useState([]);
  const [cityOptions, setCityOptions] = useState([]);
  const [isLoadingLocations, setIsLoadingLocations] = useState(false);
  const [candidateIndex, setCandidateIndex] = useState(0);
  const [selectedItemId, setSelectedItemId] = useState(
    new URLSearchParams(location.search).get("itemId") || "",
  );
  const [searchByOffer, setSearchByOffer] = useState(true);
  const [searchByWanted, setSearchByWanted] = useState(false);
  const [wantedKeyword, setWantedKeyword] = useState("");
  const [notice, setNotice] = useState(null);
  const [busy, setBusy] = useState("");
  const [itemsLoaded, setItemsLoaded] = useState(false);
  const [hasSearched, setHasSearched] = useState(false);
  const [district, setDistrict] = useState("");
  const [city, setCity] = useState("");
  const districtOptions = districtsForCity(cityOptions, city);

  const selectedOffer = ownItems.find(
    (item) => String(item.itemId) === selectedItemId,
  );
  const activeOffer = searchByOffer ? selectedOffer : null;
  const hasOfferSelected = ownItems.some(
    (item) => String(item.itemId) === selectedItemId,
  );
  const hasWantedEntered = Boolean(wantedKeyword.trim());
  const canSearch =
    ((searchByOffer && hasOfferSelected) ||
      (searchByWanted && hasWantedEntered)) &&
    !busy;
  const currentCandidate = candidates[candidateIndex] || null;
  useEffect(() => {
    if (!loggedIn) return undefined;
    let active = true;
    const controller = new AbortController();
    setItemsLoaded(false);
    setIsLoadingLocations(true);
    fetchCityLocations(controller.signal)
      .then((locations) => {
        if (active) setCityOptions(locations);
      })
      .catch((error) => {
        if (active && error.name !== "AbortError") {
          setNotice({ message: error.message, error: true });
        }
      })
      .finally(() => {
        if (active) setIsLoadingLocations(false);
      });
    request("/api/items/mine")
      .then((result) => {
        if (!active) return;
        setOwnItems(
          (Array.isArray(result?.data) ? result.data : []).filter(
            (item) => item.status === "AVAILABLE",
          ),
        );
      })
      .catch((error) => {
        if (!active) return;
        setNotice({ message: error.message, error: true });
      })
      .finally(() => {
        if (active) setItemsLoaded(true);
      });
    request("/api/categories")
      .then((result) => {
        if (active && Array.isArray(result?.data)) setCategories(result.data);
      })
      .catch((error) => {
        if (active) setNotice({ message: error.message, error: true });
      });
    return () => {
      active = false;
      controller.abort();
    };
  }, [loggedIn]);

  // Tìm món phù hợp theo tiêu chí sở hữu và khu vực.
  async function searchItems(event) {
    if (event) event.preventDefault();
    if (!canSearch) {
      setNotice({
        message:
          searchByOffer &&
          !hasOfferSelected &&
          searchByWanted &&
          !hasWantedEntered
            ? "Hãy chọn món muốn đổi hoặc nhập món cần tìm."
            : searchByOffer && !hasOfferSelected && !searchByWanted
              ? "Hãy chọn món bạn muốn đem đổi."
              : "Hãy nhập món đồ bạn đang tìm.",
        error: true,
      });
      return;
    }

    const searchStartedAt = Date.now();
    setBusy("search");
    setNotice(null);
    setCandidates([]);
    setCandidateIndex(0);
    setHasSearched(false);
    try {
      const result = await request("/api/matching/candidates", {
        method: "POST",
        body: JSON.stringify({
          myOfferItemId:
            searchByOffer && hasOfferSelected
              ? Number(selectedOffer.itemId)
              : null,
          wantedItemKeyword:
            searchByWanted && hasWantedEntered ? wantedKeyword.trim() : null,
          district: district || null,
          city: city || null,
        }),
      });
      const rows = Array.isArray(result?.data) ? result.data : [];
      setCandidates(rows);
      setHasSearched(true);
      setNotice({
        message: rows.length
          ? `Tìm thấy ${rows.length} món phù hợp.`
          : "Chưa có món phù hợp. Thử kiểm tra bài đăng hoặc thay đổi tiêu chí tìm kiếm.",
        error: false,
      });
    } catch (error) {
      setNotice({ message: error.message, error: true });
    } finally {
      const remainingSearchTime = 1700 - (Date.now() - searchStartedAt);
      if (remainingSearchTime > 0) {
        await new Promise((resolve) =>
          setTimeout(resolve, remainingSearchTime),
        );
      }
      setBusy("");
    }
  }

  // Chuyển tới ứng viên trước/sau và lưu lựa chọn món sở hữu.
  async function submitChoice(direction) {
    if (!currentCandidate || busy) return;
    if (direction === "MATCH" && !activeOffer) {
      setNotice({
        message:
          "Bật tiêu chí <Món đồ bạn muốn đổi> và chọn món của bạn để gửi yêu cầu trao đổi.",
        error: true,
      });
      return;
    }
    if (direction === "MATCH" && !currentCandidate.canRequestExchange) {
      setNotice({
        message:
          "Hai món chưa đáp ứng đủ điều kiện trao đổi hai chiều hoặc cách trao đổi không tương thích. Kiểm tra mong muốn trên cả hai bài.",
        error: true,
      });
      return;
    }
    if (direction === "PASS") {
      setCandidateIndex((index) => index + 1);
      setNotice({ message: "Đã bỏ qua món đồ này.", error: false });
      return;
    }
    setBusy(direction);
    setNotice(null);
    try {
      const result = await request("/api/deals", {
        method: "POST",
        body: JSON.stringify({
          offeredItemId: Number(activeOffer.itemId),
          requestedItemId: Number(currentCandidate.itemId),
        }),
      });
      setCandidateIndex((index) => index + 1);
      setNotice({
        message: "Đã gửi yêu cầu trao đổi. Người đăng sẽ nhận được thông báo.",
        error: false,
      });
      window.dispatchEvent(new CustomEvent("matchrequestchange"));
    } catch (error) {
      setNotice({ message: error.message, error: true });
    } finally {
      setBusy("");
    }
  }

  // Đưa bộ lọc tìm món về trạng thái ban đầu.
  function resetSearch() {
    setCandidates([]);
    setCandidateIndex(0);
    setHasSearched(false);
    setNotice(null);
  }

  return (
    <main className="shell match-shell">
      {!loggedIn ? (
        <LoginPrompt
          title="Đăng nhập để khám phá món đổi"
          description="Đăng nhập để tìm món phù hợp, gửi đề xuất và trao đổi với thành viên khác."
          next="matches.html"
        />
      ) : (
        <section className="match-experience">
          <div className="match-intro">
            <div className="match-intro-copy">
              <span className="match-kicker">TRAO ĐỔI CÓ CHỌN LỌC</span>
              <h1>Tìm món phù hợp để trao đổi</h1>
              <p>
                Ghép nhu cầu với món đồ đang có. Khi hai bên cùng quan tâm, bạn
                có thể liên hệ để thống nhất việc trao đổi.
              </p>
            </div>
            <div className="match-intro-mark" aria-hidden="true">
              <span>↔</span>
            </div>
          </div>

          <div className="match-workspace">
            <aside className="match-preferences">
              <div className="match-section-heading">
                <span className="match-step" aria-hidden="true">
                  ⌕
                </span>
                <div>
                  <h2>Tiêu chí trao đổi</h2>
                  <p>Chọn món của bạn và món muốn tìm.</p>
                </div>
              </div>
              <fieldset className="match-criteria">
                <legend>Lọc theo (có thể chọn cả hai)</legend>
                <label>
                  <input
                    type="checkbox"
                    checked={searchByOffer}
                    disabled={Boolean(busy)}
                    onChange={(event) => {
                      setSearchByOffer(event.target.checked);
                      resetSearch();
                    }}
                  />
                  <span>1. Món đồ bạn muốn đổi</span>
                </label>
                <label>
                  <input
                    type="checkbox"
                    checked={searchByWanted}
                    disabled={Boolean(busy)}
                    onChange={(event) => {
                      setSearchByWanted(event.target.checked);
                      resetSearch();
                    }}
                  />
                  <span>2. Món đồ bạn cần tìm</span>
                </label>
              </fieldset>
              {searchByOffer && itemsLoaded && !ownItems.length && (
                <div className="match-no-items">
                  <span aria-hidden="true">📦</span>
                  <strong>Bạn chưa có món đồ khả dụng</strong>
                  <p>Bạn vẫn có thể tìm theo món đồ cần tìm.</p>
                  <a className="primary-btn" href={pageUrl("post-item")}>
                    + Đăng món đồ
                  </a>
                </div>
              )}
              {searchByOffer && ownItems.length > 0 && (
                <label className="match-field">
                  <span>Món bạn muốn đổi</span>
                  <select
                    value={selectedItemId}
                    disabled={!itemsLoaded || !ownItems.length || Boolean(busy)}
                    onChange={(event) => {
                      setSelectedItemId(event.target.value);
                      resetSearch();
                    }}
                  >
                    <option value="">Chưa chọn món đồ</option>
                    {ownItems.map((item) => (
                      <option key={item.itemId} value={item.itemId}>
                        {item.title} · {formatMoney(item.estimatedValue)}
                      </option>
                    ))}
                  </select>
                </label>
              )}
              {searchByOffer && selectedOffer && (
                <div className="match-offer-preview">
                  <span className="match-offer-icon" aria-hidden="true">
                    {itemEmoji(selectedOffer)}
                  </span>
                  <span>
                    <small>MÓN ĐANG ĐEM ĐỔI</small>
                    <strong>{selectedOffer.title}</strong>
                    <em>
                      {conditionLabel(selectedOffer.conditionStatus)} ·{" "}
                      {formatMoney(selectedOffer.estimatedValue)}
                    </em>
                  </span>
                </div>
              )}
              {searchByWanted && (
                <label className="match-field">
                  <span>Món đồ bạn cần tìm</span>
                  <input
                    type="text"
                    maxLength={120}
                    disabled={Boolean(busy)}
                    placeholder="Ví dụ: tai nghe chụp tai"
                    value={wantedKeyword}
                    onKeyDown={(event) => {
                      if (event.key === "Enter") {
                        event.preventDefault();
                        searchItems(event);
                      }
                    }}
                    onChange={(event) => {
                      setWantedKeyword(event.target.value);
                      resetSearch();
                    }}
                  />
                </label>
              )}
              <label className="match-field">
                <span>Tỉnh / thành phố (không bắt buộc)</span>
                <select
                  value={city}
                  disabled={Boolean(busy) || isLoadingLocations}
                  onChange={(event) => {
                    setCity(event.target.value);
                    setDistrict("");
                    resetSearch();
                  }}
                >
                  <option value="">
                    {isLoadingLocations
                      ? "Đang tải địa giới..."
                      : "Tất cả tỉnh / thành"}
                  </option>
                  {cityOptions.map((location) => (
                    <option key={location.name} value={location.name}>
                      {location.name}
                    </option>
                  ))}
                </select>
              </label>
              <label className="match-field">
                <span>Quận / huyện (không bắt buộc)</span>
                <select
                  value={district}
                  disabled={Boolean(busy) || !city || isLoadingLocations}
                  onChange={(event) => {
                    setDistrict(event.target.value);
                    resetSearch();
                  }}
                >
                  <option value="">Tất cả quận / huyện</option>
                  {districtOptions.map((districtName) => (
                    <option key={districtName} value={districtName}>
                      {districtName}
                    </option>
                  ))}
                </select>
              </label>
              <button
                className="match-find-button"
                type="button"
                disabled={
                  !canSearch ||
                  !itemsLoaded ||
                  (!searchByOffer && !searchByWanted)
                }
                onClick={searchItems}
              >
                {busy === "search" ? (
                  <>
                    <span className="match-button-spinner" aria-hidden="true" />
                    Đang tìm món hợp...
                  </>
                ) : (
                  <>
                    <span aria-hidden="true">⌕</span>
                    Tìm món phù hợp
                  </>
                )}
              </button>
              <div className="match-safety-note">
                <span aria-hidden="true">🛡</span>
                <span>
                  Gửi yêu cầu cần chọn món của bạn và phù hợp hai chiều.
                </span>
              </div>
            </aside>

            <section className="match-discovery" aria-label="Khám phá món đồ">
              <div className="match-discovery-header">
                <div>
                  <span className="match-kicker">KẾT QUẢ ĐỀ XUẤT</span>
                  <h2>Món đồ có thể phù hợp</h2>
                </div>
                <span className="match-count">
                  {currentCandidate
                    ? `${candidateIndex + 1} / ${candidates.length}`
                    : hasSearched
                      ? "Hết danh sách"
                      : "Sẵn sàng"}
                </span>
              </div>
              {notice && (
                <p
                  className={`match-notice${notice.error ? " error" : ""}`}
                  role={notice.error ? "alert" : "status"}
                >
                  {notice.message}
                </p>
              )}
              {busy === "search" ? (
                <div className="match-deck-empty" aria-live="polite">
                  <span className="match-search-orbit" aria-hidden="true">
                    <i />
                    <i />
                    <i />
                  </span>
                  <strong>
                    Đang quét và tìm người trao đổi phù hợp với bạn...
                  </strong>
                  <span>
                    Đang đối chiếu cả hai chiều theo tiêu chí đã chọn.
                  </span>
                </div>
              ) : currentCandidate ? (
                <>
                  <div className="match-item-listing" aria-live="polite">
                    <article
                      className="match-item-card"
                      key={currentCandidate.itemId}
                    >
                      <div className="match-card-photo">
                        <CardImage item={currentCandidate} />
                        <span className="match-card-category">
                          {categories.find(
                            (category) =>
                              Number(category.categoryId) ===
                              Number(currentCandidate.categoryId),
                          )?.categoryName || "Danh mục khác"}
                        </span>
                      </div>
                      <div className="match-card-content">
                        <div className="match-card-title-row">
                          <div>
                            <span className="match-owner">
                              {currentCandidate.ownerFullName ||
                                `@${currentCandidate.ownerUsername || "thành viên"}`}
                            </span>
                            {currentCandidate.ownerFullName &&
                              currentCandidate.ownerUsername && (
                                <span className="match-owner">
                                  @{currentCandidate.ownerUsername}
                                </span>
                              )}
                            <h3>{currentCandidate.title}</h3>
                          </div>
                          <strong className="match-card-value">
                            {formatMoney(currentCandidate.estimatedValue)}
                          </strong>
                        </div>
                        <div className="match-card-tags">
                          <span>
                            {conditionLabel(currentCandidate.conditionStatus)}
                          </span>
                          <span>
                            📍{" "}
                            {[currentCandidate.district, currentCandidate.city]
                              .filter(Boolean)
                              .join(", ") || "Chưa cập nhật khu vực"}
                          </span>
                        </div>
                        <div
                          className="match-reciprocal-fit"
                          aria-live="polite"
                        >
                          {searchByWanted && (
                            <span
                              className={
                                currentCandidate.wantedMatchesPartnerOffer
                                  ? "match-fit-positive"
                                  : "match-fit-neutral"
                              }
                            >
                              {currentCandidate.wantedMatchesPartnerOffer
                                ? "Món này khớp từ khóa bạn tìm"
                                : "Món này chưa khớp từ khóa bạn tìm"}
                            </span>
                          )}
                          {activeOffer ? (
                            <>
                              <span
                                className={
                                  currentCandidate.partnerWantedMatchesMyOffer
                                    ? "match-fit-positive"
                                    : "match-fit-neutral"
                                }
                              >
                                {currentCandidate.partnerWantedMatchesMyOffer
                                  ? "Người đăng muốn đổi lấy món của bạn"
                                  : "Người đăng chưa tìm món bạn đem đổi"}
                              </span>
                              <span
                                className={
                                  currentCandidate.myOfferWantsCandidate
                                    ? "match-fit-positive"
                                    : "match-fit-neutral"
                                }
                              >
                                {currentCandidate.myOfferWantsCandidate
                                  ? "Bạn đang tìm món này"
                                  : "Bạn chưa tìm món này"}
                              </span>
                              <strong
                                className={
                                  currentCandidate.canRequestExchange
                                    ? "match-fit-positive"
                                    : "match-fit-neutral"
                                }
                              >
                                {currentCandidate.canRequestExchange
                                  ? "Có thể gửi yêu cầu trao đổi"
                                  : "Chưa phù hợp để trao đổi"}
                              </strong>
                            </>
                          ) : (
                            <span className="match-fit-neutral">
                              Bạn có thể nhắn tin với chủ món để bàn về trao
                              đổi.
                            </span>
                          )}
                        </div>
                        <p className="match-card-description">
                          {currentCandidate.description ||
                            "Chủ món chưa thêm mô tả."}
                        </p>
                        <div className="match-card-wanted">
                          <span aria-hidden="true">↗</span>
                          <div>
                            <small>CHỦ MÓN ĐANG TÌM</small>
                            <strong>
                              {currentCandidate.exchangePreference ||
                                "Đang linh hoạt với các đề xuất trao đổi"}
                            </strong>
                          </div>
                        </div>
                        <a
                          className="match-details-link"
                          href={`${pageUrl("product")}?id=${encodeURIComponent(currentCandidate.itemId)}`}
                        >
                          Xem chi tiết <span aria-hidden="true">↗</span>
                        </a>
                      </div>
                    </article>
                  </div>
                  <div className="match-item-actions">
                    <button
                      className="match-pass-button"
                      type="button"
                      disabled={Boolean(busy)}
                      onClick={() => submitChoice("PASS")}
                    >
                      <span aria-hidden="true">−</span>
                      Không phù hợp
                    </button>
                    <button
                      className="match-offer-button"
                      type="button"
                      disabled={Boolean(busy)}
                      title={
                        !activeOffer
                          ? "Mở cuộc trò chuyện với chủ món để bàn về trao đổi"
                          : currentCandidate.canRequestExchange
                            ? "Gửi yêu cầu trao đổi món này"
                            : "Hai món chưa thỏa điều kiện trao đổi hai chiều"
                      }
                      onClick={() =>
                        activeOffer
                          ? submitChoice("MATCH")
                          : startConversation()
                      }
                    >
                      <span aria-hidden="true">↔</span>
                      {!activeOffer
                        ? busy === "MESSAGE"
                          ? "Đang mở tin nhắn..."
                          : "Nhắn tin trao đổi"
                        : currentCandidate.canRequestExchange
                          ? "Gửi yêu cầu trao đổi"
                          : "Chưa khớp hai chiều"}
                    </button>
                  </div>
                </>
              ) : (
                <div className="match-deck-empty">
                  <span className="match-empty-art" aria-hidden="true">
                    {hasSearched ? "✓" : "⌕"}
                  </span>
                  <strong>
                    {hasSearched
                      ? "Không tìm thấy thêm món theo tiêu chí này"
                      : "Bắt đầu tìm món trao đổi"}
                  </strong>
                  <span>
                    {hasSearched
                      ? "Thử chọn hoặc điều chỉnh một trong hai tiêu chí tìm kiếm."
                      : "Chọn tiêu chí bên trái rồi tìm những món phù hợp với bạn."}
                  </span>
                  {hasSearched && (
                    <button
                      className="match-empty-button"
                      type="button"
                      onClick={resetSearch}
                    >
                      Chỉnh tiêu chí tìm kiếm
                    </button>
                  )}
                </div>
              )}
            </section>
          </div>
        </section>
      )}
    </main>
  );
}

// Tóm tắt cuộc trò chuyện bằng thông tin hai món hoặc tin nhắn gần nhất.
function conversationSummary(conversation) {
  const topic = conversation?.topic?.trim();
  if (topic) return `Trao đổi về ${topic}`;
  const offeredItemTitle = conversation?.offeredItemTitle?.trim();
  const targetItemTitle = conversation?.targetItemTitle?.trim();
  if (offeredItemTitle && targetItemTitle) {
    return `${offeredItemTitle} ↔ ${targetItemTitle}`;
  }
  if (targetItemTitle) return `Trao đổi về ${targetItemTitle}`;
  return conversation?.lastMessage || "Bắt đầu trao đổi qua tin nhắn";
}

// Quản lý danh sách cuộc trò chuyện, tin nhắn hiện tại và kết nối WebSocket.
function parseLocationPayload(rawContent) {
  try {
    const parsed = JSON.parse(rawContent);
    if (parsed && typeof parsed === "object") {
      return parsed;
    }
  } catch {
    return null;
  }
  return null;
}

function MessagesPage() {
  const { loggedIn, profile } = useSession();
  const [initialParams] = useState(() => {
    const params = new URLSearchParams(location.search);
    const conversationId = params.get("conversationId");
    return {
      conversation: conversationId
        ? {
            conversationId,
            otherUserId: params.get("partnerId") || "",
            dealId: params.get("dealId") || "",
            otherUsername: params.get("partnerUsername") || "",
            otherFullName: params.get("partnerName") || "",
            offeredItemId: params.get("offeredItemId") || "",
            targetItemId: params.get("targetItemId") || "",
            offeredItemTitle: params.get("myOfferTitle") || "",
            targetItemTitle: params.get("targetItemTitle") || "",
            lastMessage: "",
          }
        : null,
      dealId: params.get("dealId") || "",
    };
  });
  const initialConversation = initialParams.conversation;

  const [conversations, setConversations] = useState([]);
  const [deals, setDeals] = useState([]);
  const [selectedId, setSelectedId] = useState(
    initialConversation?.conversationId || "",
  );
  const [activeDealTab, setActiveDealTab] = useState(
    initialParams.dealId ? String(initialParams.dealId) : "ALL",
  );
  const [messages, setMessages] = useState([]);
  const [error, setError] = useState("");
  const [draft, setDraft] = useState("");
  const [busyDealAction, setBusyDealAction] = useState("");
  const [showMeetupPicker, setShowMeetupPicker] = useState(false);
  const [meetupCoords, setMeetupCoords] = useState({
    latitude: null,
    longitude: null,
  });
  const [meetupLabel, setMeetupLabel] = useState("");
  const clientRef = React.useRef(null);
  const chatMessagesRef = React.useRef(null);

  async function refreshChatLists(active = true) {
    try {
      const [convResult, dealResult] = await Promise.all([
        request("/api/conversations"),
        request("/api/deals"),
      ]);
      if (!active) return;
      const rows = Array.isArray(convResult) ? convResult : [];
      const hasInitial =
        initialConversation &&
        !rows.some(
          (row) =>
            String(row.conversationId) ===
            String(initialConversation.conversationId),
        );
      const merged = hasInitial
        ? [initialConversation, ...rows]
        : initialConversation
          ? rows.map((row) =>
              String(row.conversationId) ===
              String(initialConversation.conversationId)
                ? {
                    ...row,
                    ...initialConversation,
                    otherUserId:
                      initialConversation.otherUserId || row.otherUserId,
                    otherUsername:
                      initialConversation.otherUsername || row.otherUsername,
                    otherFullName:
                      initialConversation.otherFullName || row.otherFullName,
                    dealId: initialConversation.dealId || row.dealId,
                    offeredItemTitle:
                      initialConversation.offeredItemTitle ||
                      row.offeredItemTitle,
                    targetItemTitle:
                      initialConversation.targetItemTitle ||
                      row.targetItemTitle,
                    lastMessage:
                      row.lastMessage || initialConversation.lastMessage,
                  }
                : row,
            )
          : rows;
      setConversations(merged);
      setDeals(Array.isArray(dealResult?.data) ? dealResult.data : []);
      setSelectedId(
        (prev) =>
          prev || (merged.length ? String(merged[0].conversationId) : ""),
      );
    } catch (requestError) {
      if (active) setError(requestError.message);
    }
  }

  useEffect(() => {
    if (!loggedIn) return undefined;
    let active = true;
    const onRefresh = () => refreshChatLists(active);
    refreshChatLists(active);
    window.addEventListener("matchrequestchange", onRefresh);
    window.addEventListener("notificationreceived", onRefresh);
    return () => {
      active = false;
      window.removeEventListener("matchrequestchange", onRefresh);
      window.removeEventListener("notificationreceived", onRefresh);
    };
  }, [loggedIn]);

  useEffect(() => {
    if (!loggedIn || !selectedId) return undefined;
    let active = true;
    setError("");
    setMessages([]);
    request(`/api/conversations/${encodeURIComponent(selectedId)}/messages`)
      .then((result) => {
        if (active) setMessages(Array.isArray(result) ? result : []);
      })
      .catch((requestError) => {
        if (active) setError(requestError.message);
      });

    const token = localStorage.getItem(TOKEN_KEY);
    if (!token)
      return () => {
        active = false;
      };
    const client = new Client({
      brokerURL: `${WS_BASE}/ws`,
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 5000,
      onConnect: () =>
        client.subscribe(`/user/queue/conversations/${selectedId}`, (frame) => {
          try {
            const incoming = JSON.parse(frame.body);
            setMessages((current) =>
              current.some((entry) => entry.messageId === incoming.messageId)
                ? current
                : [...current, incoming],
            );
          } catch {
            setError("Không đọc được tin nhắn mới từ máy chủ.");
          }
        }),
      onStompError: (frame) => {
        setError(
          frame?.headers?.message ||
            "Không thể gửi tin nhắn qua kết nối thời gian thực.",
        );
      },
    });
    clientRef.current = client;
    client.activate();
    return () => {
      active = false;
      clientRef.current = null;
      client.deactivate();
    };
  }, [loggedIn, selectedId]);

  useEffect(() => {
    const container = chatMessagesRef.current;
    if (container) container.scrollTop = container.scrollHeight;
  }, [messages, activeDealTab]);

  if (!loggedIn) {
    return (
      <main className="shell">
        <LoginPrompt
          title="Đăng nhập để xem tin nhắn"
          description="Bạn cần đăng nhập để liên hệ với chủ món đồ."
          next="messages.html"
        />
      </main>
    );
  }

  const selectedConversation =
    conversations.find(
      (entry) => String(entry.conversationId) === String(selectedId),
    ) ||
    (initialConversation &&
    String(initialConversation.conversationId) === String(selectedId)
      ? initialConversation
      : null);

  const partnerId = selectedConversation?.otherUserId;
  const partnerDeals = partnerId
    ? deals.filter(
        (deal) =>
          String(deal.requesterId) === String(partnerId) ||
          String(deal.receiverId) === String(partnerId),
      )
    : [];
  const acceptedPartnerDeals = partnerDeals.filter(
    (deal) => deal.status === "ACCEPTED",
  );
  const selectedDeal =
    activeDealTab === "ALL"
      ? null
      : partnerDeals.find(
          (deal) => String(deal.dealId) === String(activeDealTab),
        ) || null;

  const canSend =
    activeDealTab === "ALL"
      ? acceptedPartnerDeals.length > 0
      : selectedDeal?.status === "ACCEPTED";
  const targetDealId =
    activeDealTab === "ALL"
      ? (acceptedPartnerDeals[0]?.dealId ?? null)
      : selectedDeal?.status === "ACCEPTED"
        ? selectedDeal.dealId
        : null;

  const visibleMessages =
    activeDealTab === "ALL"
      ? messages
      : messages.filter(
          (entry) => String(entry.dealId) === String(activeDealTab),
        );

  async function respondToChatDeal(deal, action) {
    const actionKey = `${deal.dealId}-${action}`;
    setBusyDealAction(actionKey);
    setError("");
    try {
      await request(`/api/deals/${deal.dealId}/${action}`, { method: "POST" });
      await refreshChatLists(true);
      const updatedMsgs = await request(
        `/api/conversations/${encodeURIComponent(selectedId)}/messages`,
      );
      setMessages(Array.isArray(updatedMsgs) ? updatedMsgs : []);
      window.dispatchEvent(new Event("matchrequestchange"));
    } catch (requestError) {
      setError(requestError.message);
    } finally {
      setBusyDealAction("");
    }
  }

  async function sendMessage(event) {
    event.preventDefault();
    if (!draft.trim() || !selectedId || !canSend || !targetDealId) return;
    const content = draft.trim();
    setDraft("");
    setError("");
    try {
      if (clientRef.current?.connected) {
        clientRef.current.publish({
          destination: `/app/chat/${selectedId}`,
          body: JSON.stringify({
            content,
            dealId: Number(targetDealId),
            messageType: "TEXT",
          }),
        });
      } else {
        const response = await request(
          `/api/conversations/${encodeURIComponent(selectedId)}/messages`,
          {
            method: "POST",
            body: JSON.stringify({
              content,
              dealId: Number(targetDealId),
              messageType: "TEXT",
            }),
          },
        );
        const sent = response?.data || response;
        setMessages((current) =>
          current.some((entry) => entry.messageId === sent.messageId)
            ? current
            : [...current, sent],
        );
      }
      setError("");
    } catch (requestError) {
      setDraft(content);
      setError(requestError.message);
    }
  }

  async function sendMeetupLocation() {
    if (!selectedId || !canSend || !targetDealId) return;
    if (meetupCoords.latitude == null || meetupCoords.longitude == null) {
      setError(
        "Vui lòng bấm lên bản đồ hoặc chọn 'Lấy vị trí hiện tại' để ghim điểm hẹn.",
      );
      return;
    }
    const payload = JSON.stringify({
      lat: meetupCoords.latitude,
      lng: meetupCoords.longitude,
      label: meetupLabel.trim() || "Điểm hẹn giao dịch",
    });
    setError("");
    try {
      if (clientRef.current?.connected) {
        clientRef.current.publish({
          destination: `/app/chat/${selectedId}`,
          body: JSON.stringify({
            content: payload,
            dealId: Number(targetDealId),
            messageType: "LOCATION",
          }),
        });
      } else {
        const response = await request(
          `/api/conversations/${encodeURIComponent(selectedId)}/messages`,
          {
            method: "POST",
            body: JSON.stringify({
              content: payload,
              dealId: Number(targetDealId),
              messageType: "LOCATION",
            }),
          },
        );
        const sent = response?.data || response;
        setMessages((current) =>
          current.some((entry) => entry.messageId === sent.messageId)
            ? current
            : [...current, sent],
        );
      }
      setShowMeetupPicker(false);
      setMeetupLabel("");
      setMeetupCoords({ latitude: null, longitude: null });
    } catch (requestError) {
      setError(requestError.message);
    }
  }

  function dealStatusText(status) {
    if (status === "PENDING") return "Chờ duyệt";
    if (status === "ACCEPTED") return "Đang trao đổi";
    if (status === "COMPLETED") return "Hoàn tất";
    if (status === "REJECTED") return "Đã từ chối";
    return status || "";
  }

  return (
    <main className="shell">
      <section className="chat-layout form-card">
        <aside className="conversation-list">
          <div className="eyebrow">Trao đổi</div>
          <h2>Tin nhắn</h2>
          {!conversations.length && (
            <p className="form-intro">
              Khi yêu cầu trao đổi được chấp nhận, cuộc trò chuyện sẽ xuất hiện
              tại đây.
            </p>
          )}
          {conversations.map((conversation) => (
            <button
              key={conversation.conversationId}
              className={`conversation-link${String(conversation.conversationId) === String(selectedId) ? " active" : ""}`}
              type="button"
              onClick={() => {
                setSelectedId(String(conversation.conversationId));
                setActiveDealTab("ALL");
                setShowMeetupPicker(false);
              }}
            >
              <strong>@{conversation.otherUsername}</strong>
              <span>{conversationSummary(conversation)}</span>
            </button>
          ))}
        </aside>
        <section className="chat-panel">
          {selectedConversation ? (
            <>
              <header className="chat-heading">
                <strong>@{selectedConversation.otherUsername}</strong>
                <span>{conversationSummary(selectedConversation)}</span>
              </header>

              {partnerDeals.length > 0 && (
                <div
                  className="deal-tabs"
                  role="tablist"
                  aria-label="Lọc theo giao dịch"
                >
                  <button
                    type="button"
                    role="tab"
                    aria-selected={activeDealTab === "ALL"}
                    className={`deal-tab${activeDealTab === "ALL" ? " active" : ""}`}
                    onClick={() => {
                      setActiveDealTab("ALL");
                      setShowMeetupPicker(false);
                    }}
                  >
                    Tất cả ({partnerDeals.length})
                  </button>
                  {partnerDeals.map((deal) => (
                    <button
                      key={deal.dealId}
                      type="button"
                      role="tab"
                      aria-selected={
                        String(activeDealTab) === String(deal.dealId)
                      }
                      className={`deal-tab${String(activeDealTab) === String(deal.dealId) ? " active" : ""}`}
                      onClick={() => {
                        setActiveDealTab(String(deal.dealId));
                        setShowMeetupPicker(false);
                      }}
                    >
                      #{deal.dealId} · {deal.targetItemTitle || "Món đồ"} (
                      {dealStatusText(deal.status)})
                    </button>
                  ))}
                </div>
              )}

              <div
                ref={chatMessagesRef}
                className="chat-messages"
                aria-live="polite"
              >
                {visibleMessages.map((entry) => {
                  if (entry.messageType === "DEAL_EVENT") {
                    return (
                      <div
                        key={entry.messageId}
                        className="deal-divider"
                        role="status"
                      >
                        🔄 {entry.content}
                      </div>
                    );
                  }
                  if (entry.messageType === "LOCATION") {
                    const loc = parseLocationPayload(entry.content);
                    const isMine = isOwnChatMessage(entry, profile);
                    const senderLabel = isMine
                      ? "Bạn"
                      : profileDisplayName(
                          {
                            fullName: selectedConversation?.otherFullName,
                            username: selectedConversation?.otherUsername,
                          },
                          "Người trao đổi",
                        );
                    const hasCoords =
                      loc &&
                      !loc.hidden &&
                      Number.isFinite(Number(loc.lat)) &&
                      Number.isFinite(Number(loc.lng));
                    const mapLink = hasCoords
                      ? `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(`${loc.lat},${loc.lng}`)}`
                      : "";

                    return (
                      <article
                        key={entry.messageId}
                        className={`chat-bubble${isMine ? " mine" : ""}`}
                      >
                        <span className="chat-sender">
                          {senderLabel}
                          {activeDealTab === "ALL" && entry.dealId
                            ? ` · #${entry.dealId}`
                            : ""}
                        </span>
                        {hasCoords ? (
                          <div className="chat-location-card">
                            <strong>
                              📍 {loc.label || "Điểm hẹn giao dịch"}
                            </strong>
                            <small>
                              Tọa độ: {loc.lat}, {loc.lng}
                            </small>
                            <a
                              className="ghost-btn"
                              href={mapLink}
                              target="_blank"
                              rel="noopener noreferrer"
                            >
                              Mở chỉ đường ↗
                            </a>
                          </div>
                        ) : (
                          <p className="chat-location-hidden">
                            🔒{" "}
                            {loc?.label ||
                              "Điểm hẹn đã được ẩn sau khi giao dịch kết thúc."}
                          </p>
                        )}
                        <time>
                          {new Date(
                            entry.sentAt || entry.createdAt,
                          ).toLocaleString("vi-VN")}
                        </time>
                      </article>
                    );
                  }
                  const isMine = isOwnChatMessage(entry, profile);
                  const senderLabel = isMine
                    ? "Bạn"
                    : profileDisplayName(
                        {
                          fullName: selectedConversation?.otherFullName,
                          username: selectedConversation?.otherUsername,
                        },
                        "Người trao đổi",
                      );
                  return (
                    <article
                      key={entry.messageId}
                      className={`chat-bubble${isMine ? " mine" : ""}`}
                    >
                      <span className="chat-sender">
                        {senderLabel}
                        {activeDealTab === "ALL" && entry.dealId
                          ? ` · #${entry.dealId}`
                          : ""}
                      </span>
                      <p>{entry.content}</p>
                      <time>
                        {new Date(
                          entry.sentAt || entry.createdAt,
                        ).toLocaleString("vi-VN")}
                      </time>
                    </article>
                  );
                })}
              </div>

              {canSend ? (
                <>
                  {showMeetupPicker && (
                    <div className="meetup-picker-panel">
                      <div className="meetup-picker-header">
                        <strong>
                          Chọn điểm hẹn công cộng (Giao dịch #{targetDealId})
                        </strong>
                        <button
                          type="button"
                          className="text-button"
                          onClick={() => setShowMeetupPicker(false)}
                        >
                          Đóng ×
                        </button>
                      </div>
                      <input
                        type="text"
                        maxLength={160}
                        placeholder="Tên điểm hẹn (VD: Cổng Gigamall, Highland Coffee...)"
                        value={meetupLabel}
                        onChange={(event) => setMeetupLabel(event.target.value)}
                      />
                      <LocationPickerMap
                        latitude={meetupCoords.latitude}
                        longitude={meetupCoords.longitude}
                        onChange={(lat, lng) =>
                          setMeetupCoords({ latitude: lat, longitude: lng })
                        }
                      />
                      <div className="meetup-picker-actions">
                        <button
                          type="button"
                          className="primary-btn"
                          onClick={sendMeetupLocation}
                        >
                          Gửi điểm hẹn này
                        </button>
                      </div>
                    </div>
                  )}
                  <form className="chat-compose" onSubmit={sendMessage}>
                    <button
                      type="button"
                      className="ghost-btn"
                      title="Chia sẻ điểm hẹn giao dịch"
                      onClick={() => setShowMeetupPicker((open) => !open)}
                    >
                      📍 Điểm hẹn
                    </button>
                    <input
                      aria-label="Nội dung tin nhắn"
                      value={draft}
                      onChange={(event) => setDraft(event.target.value)}
                      maxLength="2000"
                      placeholder={`Nhắn tin cho giao dịch #${targetDealId}...`}
                    />
                    <button
                      className="primary-btn"
                      type="submit"
                      disabled={!draft.trim()}
                    >
                      Gửi
                    </button>
                  </form>
                </>
              ) : (
                <div className="chat-locked-bar" role="status">
                  <span>
                    {selectedDeal?.status === "PENDING"
                      ? selectedDeal.initiatedByMe
                        ? `🔒 Yêu cầu #${selectedDeal.dealId} đang chờ chủ sở hữu chấp nhận. Bạn chưa thể nhắn tin cho giao dịch này.`
                        : `🔒 Yêu cầu #${selectedDeal.dealId} (${selectedDeal.offeredItemTitle} ↔ ${selectedDeal.targetItemTitle}) đang chờ bạn duyệt.`
                      : selectedDeal
                        ? `🔒 Giao dịch #${selectedDeal.dealId} ở trạng thái "${dealStatusText(selectedDeal.status)}" nên đã khóa nhắn tin.`
                        : "🔒 Chưa có yêu cầu trao đổi nào được chấp nhận giữa hai bạn để nhắn tin."}
                  </span>
                  {selectedDeal?.status === "PENDING" &&
                    !selectedDeal.initiatedByMe && (
                      <div className="notification-deal-actions">
                        <button
                          type="button"
                          className="primary-btn"
                          disabled={Boolean(busyDealAction)}
                          onClick={() =>
                            respondToChatDeal(selectedDeal, "accept")
                          }
                        >
                          {busyDealAction === `${selectedDeal.dealId}-accept`
                            ? "Đang duyệt..."
                            : "Chấp nhận"}
                        </button>
                        <button
                          type="button"
                          className="ghost-btn"
                          disabled={Boolean(busyDealAction)}
                          onClick={() =>
                            respondToChatDeal(selectedDeal, "reject")
                          }
                        >
                          {busyDealAction === `${selectedDeal.dealId}-reject`
                            ? "Đang từ chối..."
                            : "Từ chối"}
                        </button>
                      </div>
                    )}
                </div>
              )}
            </>
          ) : (
            <div className="empty">Chưa có cuộc trò chuyện nào được chọn.</div>
          )}
          <ToastNotice message={error} error={Boolean(error)} />
        </section>
      </section>
    </main>
  );
}

// Hiển thị và cập nhật hồ sơ, danh mục món đồ và mục yêu thích của người dùng.
function ProfilePage() {
  const { loggedIn, profile } = useSession();
  // Giữ dữ liệu hồ sơ, địa giới, tab đang xem và các thao tác đang chạy.
  const [profileData, setProfileData] = useState(profile || {});
  const [cityValue, setCityValue] = useState(profile?.city || "");
  const [districtValue, setDistrictValue] = useState(profile?.district || "");
  const [cityOptions, setCityOptions] = useState([]);
  const [isLoadingLocations, setIsLoadingLocations] = useState(false);
  const [locationLoadError, setLocationLoadError] = useState("");
  const [items, setItems] = useState([]);
  const [ownItems, setOwnItems] = useState([]);
  const [categories, setCategories] = useState([]);
  const [favoriteIds, setFavoriteIds] = useState([]);
  const [activeTab, setActiveTab] = useState("posted");
  const [message, setMessage] = useState("");
  const [isError, setIsError] = useState(false);
  const [isSaving, setIsSaving] = useState(false);
  const [uploadingImage, setUploadingImage] = useState("");
  const [deletingItemId, setDeletingItemId] = useState("");

  useEffect(() => {
    setCityValue(profileData?.city || "");
    setDistrictValue(profileData?.district || "");
  }, [profileData?.city, profileData?.district]);

  useEffect(() => {
    if (!loggedIn) return undefined;
    const controller = new AbortController();
    let active = true;
    setIsLoadingLocations(true);
    setLocationLoadError("");

    fetchCityLocations(controller.signal)
      .then((locations) => {
        if (active) setCityOptions(locations);
      })
      .catch((error) => {
        if (!active || error.name === "AbortError") return;
        setLocationLoadError(
          "Không tải được gợi ý địa giới. Bạn vẫn có thể tự nhập.",
        );
      })
      .finally(() => {
        if (active) setIsLoadingLocations(false);
      });

    return () => {
      active = false;
      controller.abort();
    };
  }, [loggedIn]);

  useEffect(() => {
    if (!loggedIn) return undefined;
    let active = true;
    Promise.all([
      request("/api/users/me"),
      request("/api/items"),
      request("/api/items/mine"),
      request("/api/categories"),
    ])
      .then(([profileResult, itemResult, ownItemResult, categoryResult]) => {
        if (!active) return;
        const freshProfile = profileResult?.data;
        if (freshProfile) {
          setProfileData(freshProfile);
          storeProfile(freshProfile);
        }
        const allItems = Array.isArray(itemResult?.data) ? itemResult.data : [];
        setItems(allItems);
        setOwnItems(
          Array.isArray(ownItemResult?.data) ? ownItemResult.data : [],
        );
        setCategories(
          categoriesFromItems(
            allItems,
            Array.isArray(categoryResult?.data) ? categoryResult.data : [],
          ),
        );
      })
      .catch((requestError) => {
        if (active) {
          setMessage(requestError.message);
          setIsError(true);
        }
      });
    return () => {
      active = false;
    };
  }, [loggedIn]);

  useEffect(() => {
    const username = profileData?.username || profile?.username;
    setFavoriteIds(readFavoriteIds(username));
    const syncFavorites = () => setFavoriteIds(readFavoriteIds(username));
    window.addEventListener("favoriteschange", syncFavorites);
    window.addEventListener("storage", syncFavorites);
    return () => {
      window.removeEventListener("favoriteschange", syncFavorites);
      window.removeEventListener("storage", syncFavorites);
    };
  }, [profileData?.username, profile?.username]);

  // Lưu thay đổi hồ sơ và đồng bộ dữ liệu xác thực.
  async function saveProfile(event) {
    event.preventDefault();
    setIsSaving(true);
    setMessage("");
    setIsError(false);
    try {
      const values = formValues(event.currentTarget);
      for (const field of [
        "phoneNumber",
        "bio",
        "address",
        "district",
        "city",
      ]) {
        if (!values[field]?.trim()) values[field] = null;
      }
      const result = await request("/api/users/me", {
        method: "PUT",
        body: JSON.stringify(values),
      });
      setProfileData(result.data);
      storeProfile(result.data);
      setMessage(result?.message || "Đã lưu thông tin cá nhân.");
    } catch (requestError) {
      setMessage(requestError.message);
      setIsError(true);
    } finally {
      setIsSaving(false);
    }
  }

  // Tải ảnh đại diện hoặc ảnh bìa và cập nhật hồ sơ.
  async function uploadProfileImage(imageKind, file) {
    if (!file) return;
    if (!file.type.startsWith("image/") || file.size > 5 * 1024 * 1024) {
      setMessage("Chọn ảnh JPG, PNG hoặc WebP, dung lượng tối đa 5 MB.");
      setIsError(true);
      return;
    }
    setUploadingImage(imageKind);
    setMessage("");
    setIsError(false);
    try {
      const formData = new FormData();
      formData.append("file", file);
      const result = await request(`/api/users/me/${imageKind}`, {
        method: "POST",
        body: formData,
      });
      setProfileData(result.data);
      storeProfile(result.data);
      setMessage(
        result?.message ||
          (imageKind === "avatar"
            ? "Đã cập nhật ảnh đại diện."
            : "Đã cập nhật ảnh bìa."),
      );
    } catch (requestError) {
      setMessage(requestError.message);
      setIsError(true);
    } finally {
      setUploadingImage("");
    }
  }

  // Xóa món đã đăng sau xác nhận và làm mới danh sách.
  async function deletePostedItem(item) {
    if (!window.confirm(`Bạn có chắc muốn ẩn bài đăng "${item.title}"?`)) {
      return;
    }
    setDeletingItemId(String(item.itemId));
    setMessage("");
    setIsError(false);
    try {
      await request(`/api/items/${encodeURIComponent(item.itemId)}`, {
        method: "DELETE",
      });
      setOwnItems((current) =>
        current.filter(
          (currentItem) => String(currentItem.itemId) !== String(item.itemId),
        ),
      );
      setItems((current) =>
        current.filter(
          (currentItem) => String(currentItem.itemId) !== String(item.itemId),
        ),
      );
      setMessage("Đã ẩn bài đăng khỏi danh sách trao đổi.");
    } catch (requestError) {
      setMessage(requestError.message);
      setIsError(true);
    } finally {
      setDeletingItemId("");
    }
  }

  if (!loggedIn)
    return (
      <main className="shell">
        <LoginPrompt
          title="Đăng nhập để xem trang cá nhân"
          description="Đăng nhập để xem và cập nhật thông tin tài khoản, ảnh đại diện và ảnh bìa."
          next="profile.html"
        />
      </main>
    );

  const postedItems = ownItems;
  const savedItems = items.filter((item) =>
    favoriteIds.includes(String(item.itemId)),
  );
  const wantedItems = postedItems.filter(
    (item) =>
      String(item.exchangePreference || "").trim() ||
      item.preferredCategoryId != null,
  );
  const profileName = profileDisplayName(profileData || profile);
  const profilePicture =
    profileAvatarUrl(profileData) || profileAvatarUrl(profile);
  const coverPicture = profileData?.coverImageUrl || profile?.coverImageUrl;
  const districtOptions = districtsForCity(cityOptions, cityValue);

  return (
    <main className="shell profile-shell">
      <div
        className={`profile-banner${coverPicture ? " has-cover" : ""}`}
        style={
          coverPicture
            ? {
                backgroundImage: `linear-gradient(90deg, rgba(20, 43, 30, .68), rgba(20, 43, 30, .12)), url("${assetUrl(coverPicture)}")`,
              }
            : undefined
        }
      >
        <div className="profile-avatar">
          <AvatarImage
            src={assetUrl(profilePicture)}
            alt={`Ảnh đại diện ${profileName}`}
            fallback={profileInitial(profileData || profile)}
          />
        </div>
        <div className="profile-copy">
          <div className="eyebrow">Trang cá nhân</div>
          <h1>{profileName}</h1>
          <p>
            @
            {profileData?.username ||
              profile?.username ||
              "Thành viên TradeHub"}
          </p>
        </div>
        {profileData?.roleName === "ROLE_ADMIN" && (
          <span className="profile-role-badge">Quản trị viên</span>
        )}
      </div>

      <section className="form-card profile-settings" id="settings">
        <div className="profile-settings-heading">
          <div>
            <div className="eyebrow">Cài đặt & tùy chỉnh</div>
            <h2>Thông tin cá nhân</h2>
            <p>Quản lý cách cộng đồng nhìn thấy bạn trên TradeHub.</p>
          </div>
        </div>
        <div className="profile-media-settings">
          <div className="profile-media-preview">
            <AvatarImage
              src={assetUrl(profilePicture)}
              fallback={profileInitial(profileData || profile)}
            />
          </div>
          <div className="profile-media-copy">
            <strong>Ảnh đại diện & ảnh bìa</strong>
            <span>JPG, PNG hoặc WebP · tối đa 5 MB mỗi ảnh.</span>
          </div>
          <label className="ghost-btn profile-upload-btn">
            {uploadingImage === "avatar" ? "Đang tải ảnh..." : "Đổi avatar"}
            <input
              type="file"
              accept="image/jpeg,image/png,image/webp"
              disabled={Boolean(uploadingImage)}
              onChange={(event) => {
                uploadProfileImage("avatar", event.target.files?.[0]);
                event.target.value = "";
              }}
            />
          </label>
          <label className="ghost-btn profile-upload-btn">
            {uploadingImage === "cover" ? "Đang tải ảnh..." : "Đổi ảnh bìa"}
            <input
              type="file"
              accept="image/jpeg,image/png,image/webp"
              disabled={Boolean(uploadingImage)}
              onChange={(event) => {
                uploadProfileImage("cover", event.target.files?.[0]);
                event.target.value = "";
              }}
            />
          </label>
        </div>
        <form
          className="form-grid profile-edit-form"
          key={JSON.stringify(profileData)}
          onSubmit={saveProfile}
        >
          <div className="field">
            <label htmlFor="profileFullName">Họ và tên</label>
            <input
              id="profileFullName"
              name="fullName"
              maxLength={100}
              required
              defaultValue={profileDisplayName(
                {
                  fullName: profileData?.fullName || profile?.fullName,
                  username: profileData?.username || profile?.username,
                },
                "",
              )}
            />
          </div>
          <div className="field">
            <label htmlFor="profileEmail">Email</label>
            <input
              id="profileEmail"
              name="email"
              type="email"
              maxLength={100}
              required
              defaultValue={profileData?.email || ""}
            />
          </div>
          <div className="field">
            <label htmlFor="profilePhone">Số điện thoại</label>
            <input
              id="profilePhone"
              name="phoneNumber"
              maxLength={15}
              defaultValue={profileData?.phoneNumber || ""}
            />
          </div>
          <div className="field">
            <label htmlFor="profileCity">Thành phố</label>
            <input
              id="profileCity"
              name="city"
              list="profile-city-options"
              maxLength={100}
              value={cityValue}
              onChange={(event) => {
                const nextCity = event.target.value;
                if (
                  normalizeLocationName(nextCity) !==
                  normalizeLocationName(cityValue)
                ) {
                  setDistrictValue("");
                }
                setCityValue(nextCity);
              }}
            />
            <datalist id="profile-city-options">
              {cityOptions.map((city) => (
                <option key={city.name} value={city.name} />
              ))}
            </datalist>
            <span className="field-hint">
              Nhập để tìm kiếm, chọn gợi ý hoặc nhập tên khác.
            </span>
          </div>
          <div className="field">
            <label htmlFor="profileDistrict">Quận / huyện</label>
            <input
              id="profileDistrict"
              name="district"
              list="profile-district-options"
              maxLength={100}
              value={districtValue}
              onChange={(event) => setDistrictValue(event.target.value)}
            />
            <datalist id="profile-district-options">
              {districtOptions.map((district) => (
                <option key={district} value={district} />
              ))}
            </datalist>
            <span
              className="field-hint"
              role={locationLoadError ? "status" : undefined}
            >
              {locationLoadError ||
                (isLoadingLocations
                  ? "Đang tải gợi ý địa giới..."
                  : cityValue && !districtOptions.length
                    ? "Chọn thành phố từ gợi ý để lọc quận/huyện; bạn vẫn có thể nhập tự do."
                    : districtOptions.length
                      ? "Gợi ý quận/huyện được lọc theo thành phố đã chọn."
                      : "Chọn hoặc nhập thành phố để xem gợi ý quận/huyện.")}
            </span>
          </div>
          <div className="field">
            <label htmlFor="profileAddress">Địa chỉ</label>
            <input
              id="profileAddress"
              name="address"
              maxLength={255}
              defaultValue={profileData?.address || ""}
            />
          </div>
          <div className="field full">
            <label htmlFor="profileBio">Giới thiệu</label>
            <textarea
              id="profileBio"
              name="bio"
              rows={3}
              maxLength={1000}
              defaultValue={profileData?.bio || ""}
            />
          </div>
          <div className="field full profile-save-row">
            <button className="primary-btn" type="submit" disabled={isSaving}>
              {isSaving ? "Đang lưu..." : "Lưu thay đổi"}
            </button>
          </div>
        </form>
        {(message || isError) && (
          <ToastNotice message={message} error={isError} />
        )}
      </section>

      <section className="form-card profile-items">
        <div
          className="auth-tabs profile-tabs"
          role="tablist"
          aria-label="Sản phẩm cá nhân"
        >
          <button
            className={`auth-tab${activeTab === "posted" ? " active" : ""}`}
            type="button"
            role="tab"
            aria-selected={activeTab === "posted"}
            onClick={() => setActiveTab("posted")}
          >
            Món đồ đã đăng ({postedItems.length})
          </button>
          <button
            className={`auth-tab${activeTab === "saved" ? " active" : ""}`}
            type="button"
            role="tab"
            aria-selected={activeTab === "saved"}
            onClick={() => setActiveTab("saved")}
          >
            Đã lưu & yêu thích ({savedItems.length})
          </button>
          <button
            className={`auth-tab${activeTab === "wanted" ? " active" : ""}`}
            type="button"
            role="tab"
            aria-selected={activeTab === "wanted"}
            onClick={() => setActiveTab("wanted")}
          >
            Món muốn trao đổi ({wantedItems.length})
          </button>
        </div>
        {activeTab === "posted" ? (
          postedItems.length ? (
            <div className="items-grid">
              {postedItems.map((item) => (
                <ItemCard
                  key={item.itemId}
                  item={item}
                  categories={categories}
                  status={item.status}
                  action={
                    <div className="profile-item-actions">
                      {[
                        "AVAILABLE",
                        "PENDING_APPROVAL",
                        "REJECTED",
                        "HIDDEN",
                      ].includes(item.status) && (
                        <a
                          className="ghost-btn"
                          href={pageUrl(
                            "post-item",
                            `?editId=${encodeURIComponent(item.itemId)}`,
                          )}
                        >
                          Chỉnh sửa
                        </a>
                      )}
                      {["AVAILABLE", "PENDING_APPROVAL", "REJECTED"].includes(
                        item.status,
                      ) && (
                        <button
                          className="text-button"
                          type="button"
                          disabled={Boolean(deletingItemId)}
                          onClick={() => deletePostedItem(item)}
                        >
                          {deletingItemId === String(item.itemId)
                            ? "Đang xóa..."
                            : "Ẩn bài đăng"}
                        </button>
                      )}
                    </div>
                  }
                />
              ))}
            </div>
          ) : (
            <div className="empty">
              Bạn chưa có bài đăng nào.{" "}
              <a href={pageUrl("post-item")}>Đăng món đầu tiên</a>
            </div>
          )
        ) : activeTab === "saved" ? (
          savedItems.length ? (
            <ItemGrid items={savedItems} categories={categories} />
          ) : (
            <div className="empty">Bạn chưa lưu món đồ yêu thích nào.</div>
          )
        ) : wantedItems.length ? (
          <div className="wanted-items-list">
            {wantedItems.map((item) => {
              const preferredCategory =
                categories.find(
                  (category) =>
                    Number(category.categoryId) ===
                    Number(item.preferredCategoryId),
                )?.categoryName || `Danh mục ${item.preferredCategoryId}`;
              const wantedTitle =
                String(item.exchangePreference || "").trim() ||
                `Món thuộc ${preferredCategory}`;
              return (
                <article className="wanted-item-card" key={item.itemId}>
                  <span className="wanted-item-icon" aria-hidden="true">
                    {itemEmoji({
                      title: wantedTitle,
                      categoryId: item.preferredCategoryId,
                    })}
                  </span>
                  <div className="wanted-item-details">
                    <span className="eyebrow">
                      Mong muốn đổi từ: {item.title}
                    </span>
                    <h3>{wantedTitle}</h3>
                    {item.preferredCategoryId != null && (
                      <span>Danh mục ưu tiên: {preferredCategory}</span>
                    )}
                    <span>
                      Món đang đăng: {formatMoney(item.estimatedValue)} ·{" "}
                      {[item.district, item.city].filter(Boolean).join(", ") ||
                        "Chưa cập nhật khu vực"}
                    </span>
                  </div>
                  <a
                    className="ghost-btn"
                    href={`${pageUrl("product")}?id=${encodeURIComponent(item.itemId)}`}
                  >
                    Xem món đang đăng
                  </a>
                </article>
              );
            })}
          </div>
        ) : (
          <div className="empty">
            <p>Bạn chưa có món đồ mong muốn nào trong bài đăng.</p>
            <a className="primary-btn" href={pageUrl("post-item")}>
              Đăng món và thêm mong muốn
            </a>
          </div>
        )}
      </section>
    </main>
  );
}

// Chuyển thời gian hoạt động gần nhất thành nhãn thời gian tương đối.
function formatLastActivity(lastActivityAt) {
  if (!lastActivityAt) return "Chưa ghi nhận hoạt động";
  const timestamp = new Date(lastActivityAt);
  if (Number.isNaN(timestamp.getTime())) return "Chưa ghi nhận hoạt động";

  const elapsed = Math.max(0, Date.now() - timestamp.getTime());
  if (elapsed < 60_000) return "Đã hoạt động dưới 1 phút trước";
  if (elapsed < 3_600_000) {
    return `Đã hoạt động ${Math.floor(elapsed / 60_000)} phút trước`;
  }
  if (elapsed < 86_400_000) {
    return `Đã hoạt động ${Math.floor(elapsed / 3_600_000)} giờ trước`;
  }
  if (elapsed < 604_800_000) {
    return `Đã hoạt động ${Math.floor(elapsed / 86_400_000)} ngày trước`;
  }
  return `Hoạt động lần cuối ${timestamp.toLocaleString("vi-VN")}`;
}

// Hiển thị thống kê quản trị và cho phép xóa tài khoản khỏi giao diện.
function AdminDashboardPage() {
  const { loggedIn, profile } = useSession();
  // Lưu kết quả dashboard, tài khoản/món đồ và mã tài khoản đang bị xóa.
  const [dashboard, setDashboard] = useState(null);
  const [accounts, setAccounts] = useState([]);
  const [listings, setListings] = useState([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [deletingAccountId, setDeletingAccountId] = useState(null);

  useEffect(() => {
    if (!loggedIn) return undefined;
    let active = true;
    Promise.all([
      request("/api/admin/dashboard"),
      request("/api/admin/accounts"),
      request("/api/admin/listings"),
    ])
      .then(([dashboardResult, accountResult, listingResult]) => {
        if (!active) return;
        setDashboard(dashboardResult?.data || null);
        setAccounts(
          Array.isArray(accountResult?.data) ? accountResult.data : [],
        );
        setListings(
          Array.isArray(listingResult?.data) ? listingResult.data : [],
        );
        setError("");
      })
      .catch((requestError) => {
        if (active) setError(requestError.message);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [loggedIn]);

  useEffect(() => {
    if (!loggedIn || profile?.roleName !== "ROLE_ADMIN") return undefined;
    let active = true;
    const refreshAdminData = () => {
      Promise.all([
        request("/api/admin/dashboard"),
        request("/api/admin/accounts"),
      ])
        .then(([dashboardResult, accountResult]) => {
          if (!active) return;
          setDashboard(dashboardResult?.data || null);
          setAccounts(
            Array.isArray(accountResult?.data) ? accountResult.data : [],
          );
          setError("");
        })
        .catch((requestError) => {
          if (active) setError(requestError.message);
        });
    };
    const interval = window.setInterval(refreshAdminData, 15000);
    return () => {
      active = false;
      window.clearInterval(interval);
    };
  }, [loggedIn, profile?.roleName]);

  // Gửi thao tác quản trị tài khoản và làm mới dữ liệu.
  async function updateAccount(accountId, route, payload) {
    try {
      const result = await request(
        `/api/admin/accounts/${accountId}/${route}`,
        {
          method: "PATCH",
          body: JSON.stringify(payload),
        },
      );
      if (result?.data) {
        setAccounts((rows) =>
          rows.map((row) => (row.userId === accountId ? result.data : row)),
        );
      }
      setError("");
    } catch (requestError) {
      setError(requestError.message);
    }
  }

  // Xóa tài khoản theo luồng quản trị và cập nhật giao diện.
  async function deleteAccount(account) {
    const confirmed = window.confirm(
      `Xóa vĩnh viễn tài khoản @${account.username}?\n\n` +
        "Tin đăng, tin nhắn và lịch sử giao dịch liên quan cũng sẽ bị xóa. " +
        "Thao tác này không thể hoàn tác.",
    );
    if (!confirmed) return;

    setDeletingAccountId(account.userId);
    try {
      await request(`/api/admin/accounts/${account.userId}`, {
        method: "DELETE",
      });

      const deletedListings = listings.filter(
        (item) => item.userId === account.userId,
      );
      const decrement = (value, amount) =>
        Math.max(0, Number(value || 0) - amount);
      setAccounts((rows) =>
        rows.filter((row) => row.userId !== account.userId),
      );
      setListings((rows) =>
        rows.filter((item) => item.userId !== account.userId),
      );
      setDashboard((current) =>
        current
          ? {
              ...current,
              accountCount: decrement(current.accountCount, 1),
              onlineAccountCount: decrement(
                current.onlineAccountCount,
                Number(account.online),
              ),
              adminCount: decrement(
                current.adminCount,
                Number(account.roleName === "ROLE_ADMIN"),
              ),
              listingCount: decrement(
                current.listingCount,
                deletedListings.length,
              ),
              availableListingCount: decrement(
                current.availableListingCount,
                deletedListings.filter((item) => item.status === "AVAILABLE")
                  .length,
              ),
              pendingReviewCount: decrement(
                current.pendingReviewCount,
                deletedListings.filter(
                  (item) => item.status === "PENDING_APPROVAL",
                ).length,
              ),
            }
          : current,
      );
      setError("");
    } catch (requestError) {
      setError(requestError.message);
    } finally {
      setDeletingAccountId(null);
    }
  }

  // Cập nhật trạng thái duyệt hoặc hiển thị của một món.
  async function updateListing(itemId, status) {
    try {
      const result = await request(`/api/admin/listings/${itemId}/status`, {
        method: "PATCH",
        body: JSON.stringify({ status }),
      });
      if (result?.data) {
        setListings((rows) =>
          rows.map((row) => (row.itemId === itemId ? result.data : row)),
        );
      }
      setError("");
    } catch (requestError) {
      setError(requestError.message);
    }
  }

  if (!loggedIn) {
    return (
      <main className="shell">
        <LoginPrompt
          title="Đăng nhập"
          description="Đăng nhập để tiếp tục sử dụng TradeHub."
          next="admin.html"
        />
      </main>
    );
  }

  if (profile?.roleName && profile.roleName !== "ROLE_ADMIN") {
    return (
      <main className="shell">
        <section className="form-card admin-denied">
          <span aria-hidden="true">🔒</span>
          <h1>Bạn không có quyền truy cập</h1>
          <p>Dashboard chỉ dành cho tài khoản có vai trò quản trị viên.</p>
          <a className="primary-btn" href={pageUrl("index")}>
            Về trang chủ
          </a>
        </section>
      </main>
    );
  }

  return (
    <main className="shell admin-shell">
      <section className="admin-heading">
        <div>
          <span className="eyebrow">TRADEHUB · QUẢN TRỊ</span>
          <h1>Dashboard quản lý</h1>
          <p>Quản lý thành viên, tin đăng và tình hình hoạt động.</p>
        </div>
        <span className="admin-role-chip">ROLE_ADMIN</span>
      </section>
      {error && <ToastNotice message={error} error />}
      {loading ? (
        <div className="empty">Đang tải dữ liệu quản trị...</div>
      ) : (
        <>
          <section className="admin-stat-grid" aria-label="Thống kê">
            {[
              ["Tài khoản", dashboard?.accountCount],
              ["Đang trực tuyến", dashboard?.onlineAccountCount],
              ["Quản trị viên", dashboard?.adminCount],
              ["Tổng tin đăng", dashboard?.listingCount],
              ["Đang hiển thị", dashboard?.availableListingCount],
              ["Chờ duyệt", dashboard?.pendingReviewCount],
            ].map(([label, count]) => (
              <article className="admin-stat-card" key={label}>
                <span>{label}</span>
                <strong>{Number(count || 0).toLocaleString("vi-VN")}</strong>
              </article>
            ))}
          </section>

          <section className="form-card admin-panel">
            <div className="admin-panel-heading">
              <div>
                <span className="eyebrow">THÀNH VIÊN</span>
                <h2>Quản lý tài khoản</h2>
              </div>
              <span>{accounts.length} tài khoản</span>
            </div>
            <div className="admin-table-wrap">
              <table className="admin-table">
                <thead>
                  <tr>
                    <th>Tài khoản</th>
                    <th>Email</th>
                    <th>Vai trò</th>
                    <th>Trạng thái truy cập</th>
                    <th>Trạng thái tài khoản</th>
                    <th>Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {accounts.map((account) => (
                    <tr key={account.userId}>
                      <td>
                        <strong>{profileDisplayName(account)}</strong>
                        <small>@{account.username}</small>
                      </td>
                      <td>{account.email}</td>
                      <td>
                        <select
                          aria-label={`Vai trò của ${account.username}`}
                          value={account.roleName}
                          onChange={(event) =>
                            updateAccount(account.userId, "role", {
                              roleName: event.target.value,
                            })
                          }
                        >
                          <option value="ROLE_USER">Người dùng</option>
                          <option value="ROLE_MODERATOR">Điều hành viên</option>
                          <option value="ROLE_ADMIN">Quản trị viên</option>
                        </select>
                      </td>
                      <td>
                        <span
                          className={`admin-presence${account.online ? " online" : ""}`}
                        >
                          <span
                            className="admin-presence-dot"
                            aria-hidden="true"
                          />
                          {account.online
                            ? "Đang trực tuyến"
                            : formatLastActivity(account.lastActivityAt)}
                        </span>
                      </td>
                      <td>
                        <button
                          className={`admin-status-toggle${account.active ? " active" : ""}`}
                          type="button"
                          aria-pressed={account.active}
                          aria-label={
                            account.active
                              ? `Vô hiệu hóa tài khoản ${account.username}`
                              : `Kích hoạt tài khoản ${account.username}`
                          }
                          onClick={() =>
                            updateAccount(account.userId, "status", {
                              active: !account.active,
                            })
                          }
                        >
                          {account.active ? "Đã kích hoạt" : "Đã khóa"}
                        </button>
                      </td>
                      <td>
                        <button
                          className="admin-delete-btn"
                          type="button"
                          disabled={
                            deletingAccountId === account.userId ||
                            account.username === profile?.username
                          }
                          title={
                            account.username === profile?.username
                              ? "Không thể tự xóa tài khoản quản trị"
                              : "Xóa vĩnh viễn tài khoản"
                          }
                          onClick={() => deleteAccount(account)}
                        >
                          {deletingAccountId === account.userId
                            ? "Đang xóa..."
                            : "Xóa"}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>

          <section className="form-card admin-panel">
            <div className="admin-panel-heading">
              <div>
                <span className="eyebrow">NỘI DUNG</span>
                <h2>Kiểm duyệt tin đăng</h2>
              </div>
              <span>{listings.length} tin đăng</span>
            </div>
            <div className="admin-table-wrap">
              <table className="admin-table">
                <thead>
                  <tr>
                    <th>Món đồ</th>
                    <th>Người đăng</th>
                    <th>Khu vực</th>
                    <th>Giá trị ước tính</th>
                    <th>Trạng thái</th>
                  </tr>
                </thead>
                <tbody>
                  {listings.map((item) => (
                    <tr key={item.itemId}>
                      <td>
                        <strong>{item.title}</strong>
                        <small>ID #{item.itemId}</small>
                      </td>
                      <td>Thành viên #{item.userId}</td>
                      <td>
                        {[item.district, item.city]
                          .filter(Boolean)
                          .join(", ") || "—"}
                      </td>
                      <td>{formatMoney(item.estimatedValue)}</td>
                      <td>
                        <select
                          aria-label={`Trạng thái tin đăng ${item.title}`}
                          value={item.status}
                          disabled={["TRADING", "EXCHANGED"].includes(
                            item.status,
                          )}
                          onChange={(event) =>
                            updateListing(item.itemId, event.target.value)
                          }
                        >
                          <option value="PENDING_APPROVAL">Chờ duyệt</option>
                          <option value="AVAILABLE">Đang hiển thị</option>
                          <option value="HIDDEN">Đã ẩn</option>
                          <option value="REJECTED">Từ chối</option>
                          {["TRADING", "EXCHANGED"].includes(item.status) && (
                            <option value={item.status}>{item.status}</option>
                          )}
                        </select>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
        </>
      )}
    </main>
  );
}

// Chọn trang React theo thuộc tính data-page và duy trì phiên thực thời.
function App() {
  const { loggedIn } = useSession();
  const page = document.body.dataset.page;
  useEffect(() => {
    if (!loggedIn || !localStorage.getItem(TOKEN_KEY)) return undefined;
    let active = true;
    let inFlight = false;
    const reportActivity = async () => {
      if (!active || inFlight || document.visibilityState === "hidden") return;
      inFlight = true;
      try {
        await request("/api/users/me/activity", { method: "POST" });
      } catch (error) {
        console.error("Could not update account activity status.", error);
      } finally {
        inFlight = false;
      }
    };
    const onVisibilityChange = () => {
      if (document.visibilityState === "visible") reportActivity();
    };
    reportActivity();
    const interval = window.setInterval(reportActivity, 30000);
    document.addEventListener("visibilitychange", onVisibilityChange);
    return () => {
      active = false;
      window.clearInterval(interval);
      document.removeEventListener("visibilitychange", onVisibilityChange);
    };
  }, [loggedIn]);

  useEffect(() => {
    if (!loggedIn) return undefined;
    const token = localStorage.getItem(TOKEN_KEY);
    if (!token) return undefined;
    const client = new Client({
      brokerURL: `${WS_BASE}/ws`,
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 5000,
      onConnect: () =>
        client.subscribe("/user/queue/matches", (frame) => {
          const event = JSON.parse(frame.body);
          window.dispatchEvent(
            new CustomEvent("notificationreceived", { detail: event }),
          );
          if (event.conversationId && event.type !== "NEW_MESSAGE") {
            const params = new URLSearchParams({
              conversationId: String(event.conversationId),
              dealId: String(event.dealId || ""),
              partnerId: String(event.partnerId || ""),
              partnerUsername: event.partnerUsername || "",
              partnerName: event.partnerName || "",
              offeredItemId: String(event.offeredItemId || ""),
              targetItemId: String(event.targetItemId || ""),
              myOfferTitle: event.offeredItemTitle || "",
              targetItemTitle: event.targetItemTitle || "",
            });
            window.location.href = `${pageUrl("messages")}?${params.toString()}`;
          } else if (event.type !== "NEW_MESSAGE") {
            window.dispatchEvent(new Event("matchrequestchange"));
          }
        }),
    });
    client.activate();
    return () => {
      client.deactivate();
    };
  }, [loggedIn]);
  let content;
  if (page === "catalog") content = <CatalogPage />;
  else if (page === "category") content = <CatalogPage categoryPage />;
  else if (page === "product") content = <ProductPage />;
  else if (page === "exchange-confirmation")
    content = <ExchangeConfirmationPage />;
  else if (page === "account") content = <AccountPage />;
  else if (page === "post") content = <PostPage />;
  else if (page === "matches") content = <MatchesPage />;
  else if (page === "messages") content = <MessagesPage />;
  else if (page === "profile") content = <ProfilePage />;
  else if (page === "admin") content = <AdminDashboardPage />;
  else
    content = (
      <main className="shell">
        <div className="empty">Không tìm thấy trang.</div>
      </main>
    );
  return (
    <>
      <Header />
      {content}
      <Footer />
    </>
  );
}

createRoot(document.getElementById("root")).render(<App />);
