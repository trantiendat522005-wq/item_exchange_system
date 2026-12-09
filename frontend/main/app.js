export const API_BASE = (
  import.meta.env.VITE_API_BASE_URL ??
  (import.meta.env.DEV ? "" : "http://localhost:8080")
).replace(/\/+$/, "");
export const WS_BASE = API_BASE
  ? API_BASE.replace(/^http/, "ws")
  : `${location.protocol === "https:" ? "wss:" : "ws:"}//${location.host}`;
export const SITE_NAME = "TradeHub";
export const TOKEN_KEY = "doi-do-token";
export const PROFILE_KEY = "doi-do-profile";
export const pageUrl = (page, query = "") => `${page}.html${query}`;

// Chuyển dữ liệu văn bản thành chuỗi an toàn khi chèn vào HTML.
export function escapeHtml(value) {
  return String(value ?? "").replace(
    /[&<>"']/g,
    (char) =>
      ({
        "&": "&amp;",
        "<": "&lt;",
        ">": "&gt;",
        '"': "&quot;",
        "'": "&#39;",
      })[char],
  );
}

// Định dạng giá tiền theo chuẩn Việt Nam hoặc báo giá chưa xác định.
export function formatMoney(value) {
  const amount = Number(value);
  return Number.isFinite(amount)
    ? `${new Intl.NumberFormat("vi-VN").format(amount)} VND`
    : "Thỏa thuận";
}

// Chuyển trạng thái tình trạng sản phẩm sang nhãn hiển thị.
export function conditionLabel(value) {
  return (
    {
      LIKE_NEW: "Như mới",
      USED_GOOD: "Đã qua sử dụng · tốt",
      USED: "Đã qua sử dụng",
    }[value] ||
    value ||
    "Chưa cập nhật"
  );
}

// Chuyển trạng thái duyệt và giao dịch của món đồ sang nhãn hiển thị.
export function itemStatusLabel(value) {
  return (
    {
      PENDING_APPROVAL: "Chờ duyệt",
      AVAILABLE: "Đang hiển thị",
      HIDDEN: "Đã ẩn",
      REJECTED: "Bị từ chối",
      TRADING: "Đang giao dịch",
      EXCHANGED: "Đã trao đổi",
    }[value] ||
    value ||
    "Không rõ"
  );
}

// Chuyển phương thức trao đổi sang nhãn thuận tiện cho người dùng.
export function tradeLabel(value) {
  return (
    { BOTH: "Trao đổi hoặc bán", EXCHANGE: "Trao đổi", SELL: "Bán" }[value] ||
    value ||
    "Chưa cập nhật"
  );
}

// Chọn biểu tượng danh mục dựa trên tên danh mục.
export function categoryEmoji(category) {
  const name = (category?.categoryName || "").toLowerCase();
  if (/điện tử|điện thoại/.test(name)) return "📱";
  if (/sách|giáo trình/.test(name)) return "📚";
  if (/thời trang|quần áo/.test(name)) return "👕";
  if (/gia dụng|nhà cửa/.test(name)) return "🏠";
  if (/thể thao/.test(name)) return "⚽";
  if (/xe|phương tiện/.test(name)) return "🚲";
  return "🧩";
}

// Chọn biểu tượng sản phẩm dựa trên tiêu đề hoặc mã danh mục.
export function itemEmoji(item) {
  const text = `${item.title ?? ""} ${item.categoryId ?? ""}`.toLowerCase();
  if (/sách|book/.test(text)) return "📚";
  if (/điện thoại|phone/.test(text)) return "📱";
  if (/tai nghe|headphone/.test(text)) return "🎧";
  if (/bàn phím|keyboard/.test(text)) return "⌨️";
  if (/áo|quần|fashion/.test(text)) return "👕";
  if (/xe|bike/.test(text)) return "🚲";
  return "📦";
}

// Lấy ký tự đầu của tên đăng nhập để dùng làm avatar dự phòng.
export function profileInitial(profile) {
  const username = String(profile?.username ?? "").trim();
  return [...username][0]?.toLocaleUpperCase("vi") || "👤";
}

// Kiểm tra và trả về đường dẫn avatar hợp lệ (Cloudinary hoặc /uploads cũ).
export function profileAvatarUrl(profile) {
  const avatarUrl = String(profile?.avatarUrl ?? "").trim();
  if (!avatarUrl) return "";

  // Chấp nhận ảnh lưu trên Cloudinary
  if (/^https:\/\/res\.cloudinary\.com\/[^\s"'<>]+$/i.test(avatarUrl)) {
    return avatarUrl;
  }

  // Giữ tương thích với ảnh cũ trong thư mục /uploads
  if (/^\/uploads\/\d+\/avatar-[\w-]+\.(?:jpe?g|png|webp)$/i.test(avatarUrl)) {
    return assetUrl(avatarUrl);
  }

  return "";
}

// Ưu tiên tên đầy đủ, sau đó dùng tên đăng nhập làm tên hiển thị.
export function profileDisplayName(profile, fallback = "Tài khoản") {
  const fullName = String(profile?.fullName ?? "").trim();
  if (fullName && !/[?\uFFFD]/.test(fullName)) return fullName;

  const username = String(profile?.username ?? "").trim();
  return username && !/[?\uFFFD]/.test(username) ? username : fallback;
}

// Xác định tin nhắn có thuộc tài khoản hiện tại hay không.
export function isOwnChatMessage(message, profile) {
  const currentUserId = profile?.userId ?? profile?.id;
  return (
    currentUserId != null &&
    message?.senderId != null &&
    String(message.senderId) === String(currentUserId)
  );
}

// Tạo nội dung thông báo ngắn gọn từ sự kiện giao dịch hoặc tin nhắn.
export function notificationMessageFromEvent(event) {
  const partner =
    event?.partnerName || event?.partnerUsername || "Một thành viên";
  const offeredItem = event?.offeredItemTitle || "món đồ được đề nghị";
  const targetItem = event?.targetItemTitle || "món đồ bạn đăng";

  if (event?.type === "NEW_MESSAGE") {
    const title = event.title || `${partner} nhắn về ${targetItem}`;
    return event.content ? `${title}: ${event.content}` : title;
  }
  if (event?.type === "DEAL_REQUEST") {
    return `${partner} muốn đổi ${offeredItem} lấy ${targetItem}.`;
  }
  if (event?.type === "DEAL_ACCEPTED") {
    return `${partner} đã chấp nhận yêu cầu trao đổi của bạn.`;
  }
  if (event?.type === "DEAL_REJECTED") {
    return `${partner} đã từ chối yêu cầu trao đổi của bạn.`;
  }
  return "Bạn có thông báo mới về yêu cầu trao đổi.";
}

// Ưu tiên danh mục từ máy chủ, hoặc suy ra danh mục từ danh sách sản phẩm.
export function categoriesFromItems(items, databaseCategories = []) {
  if (databaseCategories.length) return databaseCategories;
  const categoryNames = new Map([
    [1, "Sách & học tập"],
    [2, "Thời trang & phụ kiện"],
    [3, "Đồ điện tử"],
    [4, "Thể thao & giải trí"],
    [5, "Đồ gia dụng & nội thất"],
  ]);
  const categoryIds = [
    ...new Set(
      items
        .map((item) => item.categoryId)
        .filter((categoryId) => categoryId != null),
    ),
  ];
  return categoryIds.map((categoryId) => ({
    categoryId,
    categoryName:
      categoryNames.get(Number(categoryId)) || `Danh mục ${categoryId}`,
  }));
}

// Chuẩn hóa URL tài nguyên để trỏ tới API hoặc giữ nguyên URL ngoài (Cloudinary, data, blob).
export function assetUrl(url) {
  const cleaned = String(url ?? "").trim();
  if (!cleaned) return "";
  if (/^(https?:\/\/|data:|blob:)/i.test(cleaned)) return cleaned;
  return `${API_BASE}${cleaned.startsWith("/") ? cleaned : `/${cleaned}`}`;
}

// Lưu hồ sơ đăng nhập và phát tín hiệu để giao diện đồng bộ.
export function storeProfile(profile) {
  localStorage.setItem(PROFILE_KEY, JSON.stringify(profile));
  window.dispatchEvent(new Event("authchange"));
}

// Xóa dữ liệu phiên đăng nhập khỏi bộ nhớ trình duyệt.
export function clearSession() {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(PROFILE_KEY);
}

// Gọi API chung: thêm token, phân tích phản hồi và phát hiện phiên hết hạn.
export async function request(path, options = {}) {
  const headers = new Headers(options.headers || {});
  if (
    options.body &&
    !(options.body instanceof FormData) &&
    !headers.has("Content-Type")
  ) {
    headers.set("Content-Type", "application/json");
  }
  const token = localStorage.getItem(TOKEN_KEY);
  if (token) headers.set("Authorization", `Bearer ${token}`);

  let response;
  try {
    response = await fetch(`${API_BASE}${path}`, { ...options, headers });
  } catch {
    throw new Error(
      "Không kết nối được backend tại localhost:8080. Hãy kiểm tra backend đang chạy.",
    );
  }

  const text = await response.text();
  let payload;
  try {
    payload = text ? JSON.parse(text) : null;
  } catch {
    payload = text;
  }
  if (!response.ok) {
    const shouldValidateSession =
      response.status === 401 && token && !path.startsWith("/api/auth/");
    let sessionInvalid = shouldValidateSession && path === "/api/users/me";
    let sessionValid = false;
    if (shouldValidateSession && !sessionInvalid) {
      try {
        const validationResponse = await fetch(`${API_BASE}/api/users/me`, {
          headers: new Headers({ Authorization: `Bearer ${token}` }),
        });
        sessionInvalid = validationResponse.status === 401;
        sessionValid = validationResponse.ok;
      } catch {
        sessionValid = false;
      }
    }

    const error = new Error(
      sessionInvalid
        ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
        : sessionValid
          ? `Không gửi được yêu cầu (${response.status}). Phiên đăng nhập vẫn còn.`
          : payload && typeof payload === "object"
            ? payload.message ||
              payload.error ||
              `Yêu cầu thất bại (${response.status})`
            : `Yêu cầu thất bại (${response.status})`,
    );
    error.status = response.status;
    if (sessionInvalid) {
      clearSession();
      window.dispatchEvent(new Event("authchange"));
    }
    throw error;
  }
  return payload;
}

// Thu thập nhanh các trường có tên trong form thành object.
export function formValues(form) {
  return Object.fromEntries(new FormData(form).entries());
}

async function fetchWithRetry(url, options = {}, retries = 2, delayMs = 2500) {
  const method = (options.method || "GET").toUpperCase();

  for (let i = 0; i <= retries; i++) {
    try {
      const response = await fetch(url, options);
      // 502/504 thường do Render đang cold-start hoặc restart; 503 chỉ retry với GET
      const shouldRetry =
        response.status === 502 ||
        response.status === 504 ||
        (response.status === 503 && method === "GET");

      if (shouldRetry && i < retries) {
        await new Promise((r) => setTimeout(r, delayMs));
        continue;
      }
      return response;
    } catch (err) {
      if (i === retries) throw err;
      await new Promise((r) => setTimeout(r, delayMs));
    }
  }
}

// Gọi API chung: thêm token, phân tích phản hồi và phát hiện phiên hết hạn.
export async function request(path, options = {}) {
  const headers = new Headers(options.headers || {});
  if (
    options.body &&
    !(options.body instanceof FormData) &&
    !headers.has("Content-Type")
  ) {
    headers.set("Content-Type", "application/json");
  }
  const token = localStorage.getItem(TOKEN_KEY);
  if (token) headers.set("Authorization", `Bearer ${token}`);

  let response;
  try {
    response = await fetchWithRetry(`${API_BASE}${path}`, {
      ...options,
      headers,
    });
  } catch {
    throw new Error(
      import.meta.env.DEV
        ? "Không kết nối được backend tại localhost:8080. Hãy kiểm tra backend đang chạy."
        : "Không kết nối được máy chủ. Hệ thống có thể đang khởi động lại, vui lòng thử lại sau vài giây.",
    );
  }

  const text = await response.text();
  let payload;
  try {
    payload = text ? JSON.parse(text) : null;
  } catch {
    payload = text;
  }
  if (!response.ok) {
    const shouldValidateSession =
      response.status === 401 && token && !path.startsWith("/api/auth/");
    let sessionInvalid = shouldValidateSession && path === "/api/users/me";
    let sessionValid = false;
    if (shouldValidateSession && !sessionInvalid) {
      try {
        const validationResponse = await fetch(`${API_BASE}/api/users/me`, {
          headers: new Headers({ Authorization: `Bearer ${token}` }),
        });
        sessionInvalid = validationResponse.status === 401;
        sessionValid = validationResponse.ok;
      } catch {
        sessionValid = false;
      }
    }

    const error = new Error(
      sessionInvalid
        ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
        : sessionValid
          ? `Không gửi được yêu cầu (${response.status}). Phiên đăng nhập vẫn còn.`
          : payload && typeof payload === "object"
            ? payload.message ||
              payload.error ||
              `Yêu cầu thất bại (${response.status})`
            : `Yêu cầu thất bại (${response.status})`,
    );
    error.status = response.status;
    if (sessionInvalid) {
      clearSession();
      window.dispatchEvent(new Event("authchange"));
    }
    throw error;
  }
  return payload;
}
