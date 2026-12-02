import { afterEach, describe, expect, it, vi } from "vitest";

globalThis.location = {
  protocol: "http:",
  host: "localhost",
};

const {
  categoriesFromItems,
  isOwnChatMessage,
  notificationMessageFromEvent,
  profileAvatarUrl,
  profileDisplayName,
  profileInitial,
  request,
  TOKEN_KEY,
} = await import("./app.js");

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("TradeHub shared data helpers", () => {
  it("identifies chat messages by sender ID rather than an absent username field", () => {
    expect(isOwnChatMessage({ senderId: 12 }, { userId: "12" })).toBe(true);
    expect(isOwnChatMessage({ senderId: 13 }, { userId: 12 })).toBe(false);
    expect(isOwnChatMessage({ senderId: 12 }, null)).toBe(false);
  });

  it("uses the category names supplied by the database", () => {
    const categories = [
      { categoryId: 31, categoryName: "Tên trong cơ sở dữ liệu" },
    ];

    expect(
      categoriesFromItems([{ categoryId: 31 }], categories),
    ).toEqual(categories);
  });

  it("keeps unique item categories when no database categories are supplied", () => {
    expect(
      categoriesFromItems([
        { categoryId: 1 },
        { categoryId: 1 },
        { categoryId: 88 },
        { categoryId: null },
      ]),
    ).toEqual([
      { categoryId: 1, categoryName: "Sách & học tập" },
      { categoryId: 88, categoryName: "Danh mục 88" },
    ]);
  });

  it("uses the username initial for the default avatar", () => {
    expect(profileInitial({ fullName: "Nguyễn An", username: "tradehub" })).toBe("T");
    expect(profileInitial({ username: "đạt" })).toBe("Đ");
    expect(profileInitial({ fullName: "Nguyễn An" })).toBe("👤");
  });

  it("uses only uploaded local files as profile avatars", () => {
    expect(
      profileAvatarUrl({ avatarUrl: "/uploads/42/avatar-abc-123.jpg" }),
    ).toBe("/uploads/42/avatar-abc-123.jpg");
    expect(
      profileAvatarUrl({ avatarUrl: "https://random-avatar.example/image.jpg" }),
    ).toBe("");
    expect(
      profileAvatarUrl({ avatarUrl: "/uploads/42/cover-abc-123.jpg" }),
    ).toBe("");
  });

  it("falls back to the username when the stored full name is corrupted", () => {
    expect(
      profileDisplayName({ fullName: "Tr?n ??t", username: "tiendat20051" }),
    ).toBe("tiendat20051");
    expect(
      profileDisplayName({ fullName: "Nguyễn An", username: "nguyenan" }),
    ).toBe("Nguyễn An");
  });

  it("formats a real-time exchange request notification with item details", () => {
    expect(
      notificationMessageFromEvent({
        type: "DEAL_REQUEST",
        partnerName: "Nguyễn An",
        offeredItemTitle: "Bàn phím",
        targetItemTitle: "Tai nghe",
      }),
    ).toBe("Nguyễn An muốn đổi Bàn phím lấy Tai nghe.");
  });

  it("formats a new-message notification with its conversation topic", () => {
    expect(
      notificationMessageFromEvent({
        type: "NEW_MESSAGE",
        title: "@nguyenan nhắn về Máy ảnh Canon",
        content: "Tôi muốn trao đổi về món này.",
      }),
    ).toBe("@nguyenan nhắn về Máy ảnh Canon: Tôi muốn trao đổi về món này.");
  });

  it("formats acceptance and rejection notifications", () => {
    expect(
      notificationMessageFromEvent({
        type: "DEAL_ACCEPTED",
        partnerUsername: "minh",
      }),
    ).toBe("minh đã chấp nhận yêu cầu trao đổi của bạn.");
    expect(
      notificationMessageFromEvent({
        type: "DEAL_REJECTED",
        partnerUsername: "minh",
      }),
    ).toBe("minh đã từ chối yêu cầu trao đổi của bạn.");
  });

  it("sends the JWT to matching APIs and preserves the session on 403", async () => {
    const values = new Map([[TOKEN_KEY, "valid-session-token"]]);
    vi.stubGlobal("localStorage", {
      getItem: (key) => values.get(key) || null,
      removeItem: (key) => values.delete(key),
    });
    const fetchMock = vi.fn(async () => new Response(
      JSON.stringify({ status: 403, message: "Forbidden" }),
      { status: 403, headers: { "Content-Type": "application/json" } },
    ));
    vi.stubGlobal("fetch", fetchMock);

    await expect(request("/api/deals")).rejects.toMatchObject({ status: 403 });

    expect(fetchMock.mock.calls[0][1].headers.get("Authorization"))
      .toBe("Bearer valid-session-token");
    expect(values.get(TOKEN_KEY)).toBe("valid-session-token");
  });

  it("preserves the session when a deal endpoint rejects a request but the session is valid", async () => {
    const values = new Map([[TOKEN_KEY, "valid-session-token"]]);
    vi.stubGlobal("localStorage", {
      getItem: (key) => values.get(key) || null,
      removeItem: (key) => values.delete(key),
    });
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(
        JSON.stringify({ status: 401, error: "Unauthorized" }),
        { status: 401, headers: { "Content-Type": "application/json" } },
      ))
      .mockResolvedValueOnce(new Response(
        JSON.stringify({ status: 200, data: { username: "tradehub" } }),
        { status: 200, headers: { "Content-Type": "application/json" } },
      ));
    vi.stubGlobal("fetch", fetchMock);

    await expect(request("/api/deals", { method: "POST", body: "{}" }))
      .rejects.toMatchObject({
        status: 401,
        message: "Không gửi được yêu cầu (401). Phiên đăng nhập vẫn còn.",
      });

    expect(values.get(TOKEN_KEY)).toBe("valid-session-token");
    expect(fetchMock.mock.calls[1][0]).toBe("/api/users/me");
  });

  it("clears the session only after the backend confirms the token is invalid", async () => {
    const values = new Map([[TOKEN_KEY, "expired-session-token"]]);
    vi.stubGlobal("localStorage", {
      getItem: (key) => values.get(key) || null,
      removeItem: (key) => values.delete(key),
    });
    vi.stubGlobal("window", { dispatchEvent: vi.fn() });
    const unauthorized = () => new Response(
      JSON.stringify({ status: 401, message: "Unauthorized" }),
      { status: 401, headers: { "Content-Type": "application/json" } },
    );
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce(unauthorized())
      .mockResolvedValueOnce(unauthorized()));

    await expect(request("/api/deals", { method: "POST", body: "{}" }))
      .rejects.toMatchObject({ status: 401 });

    expect(values.has(TOKEN_KEY)).toBe(false);
  });
});
