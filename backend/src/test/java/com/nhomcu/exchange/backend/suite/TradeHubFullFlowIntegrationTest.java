package com.nhomcu.exchange.backend.suite;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import com.jayway.jsonpath.JsonPath;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("3. Full E2E Flow Test - Kiểm thử toàn bộ API, bảo mật và nghiệp vụ TradeHub")
class TradeHubFullFlowIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final String runTag = String.valueOf(System.currentTimeMillis());

    private String userAUsername;
    private String userBUsername;
    private String adminUsername;
    private String disposableUsername;

    private String tokenA;
    private String tokenB;
    private String adminToken;

    private Long categoryId = 1L;
    private Long itemAId;
    private Long itemBId;
    private Long dealId;
    private Long conversationId;
    private Long disposableUserId;

    @BeforeAll
    void initTestIdentifiers() {
        userAUsername = "e2e_user_a_" + runTag;
        userBUsername = "e2e_user_b_" + runTag;
        adminUsername = "e2e_admin_" + runTag;
        disposableUsername = "e2e_delete_" + runTag;
        ensureSeedDataForH2IfEmpty();
    }

    // ==================== 1. BẢO MẬT & PUBLIC API ====================

    @Test
    @Order(1)
    @DisplayName("B1: Endpoint công khai mở bình thường; endpoint bảo vệ chặn khi thiếu JWT")
    void publicAndProtectedEndpointsSecurity() throws Exception {
        var categoriesRes = send("GET", "/api/categories", null, null);
        assertEquals(200, categoriesRes.statusCode(), "GET /api/categories phải trả 200: " + categoriesRes.body());

        Long foundCatId = extractFirstLong(categoriesRes.body(),
                "$[0].categoryId", "$[0].id", "$.data[0].categoryId", "$.data[0].id");
        if (foundCatId != null) {
            categoryId = foundCatId;
        }

        var itemsRes = send("GET", "/api/items", null, null);
        assertEquals(200, itemsRes.statusCode(), "GET /api/items công khai phải trả 200: " + itemsRes.body());

        var profileNoAuth = send("GET", "/api/users/me", null, null);
        assertTrue(profileNoAuth.statusCode() == 401 || profileNoAuth.statusCode() == 403,
                "GET /api/users/me thiếu JWT phải trả 401/403 nhưng nhận " + profileNoAuth.statusCode());

        var adminNoAuth = send("GET", "/api/admin/dashboard", null, null);
        assertTrue(adminNoAuth.statusCode() == 401 || adminNoAuth.statusCode() == 403,
                "GET /api/admin/dashboard thiếu JWT phải trả 401/403 nhưng nhận " + adminNoAuth.statusCode());
    }

    // ==================== 2. ĐĂNG KÝ & ĐĂNG NHẬP JWT ====================

    @Test
    @Order(2)
    @DisplayName("B2: Đăng ký User A, User B, Admin; kiểm tra chặn trùng tài khoản và sai mật khẩu")
    void registerAndLoginFlow() throws Exception {
        assert2xx(registerUser(userAUsername, userAUsername + "@tradehub.test", "Nguyễn Minh Anh"), "Đăng ký User A");
        assert2xx(registerUser(userBUsername, userBUsername + "@tradehub.test", "Trần Quốc Bảo"), "Đăng ký User B");
        assert2xx(registerUser(adminUsername, adminUsername + "@tradehub.test", "Quản Trị Viên Test"), "Đăng ký Admin");

        var dupRes = registerUser(userAUsername, "other_" + runTag + "@tradehub.test", "Trùng Tên");
        assertTrue(dupRes.statusCode() >= 400 && dupRes.statusCode() < 500,
                "Đăng ký trùng username phải trả 4xx nhưng nhận " + dupRes.statusCode());

        var wrongPw = loginUser(userAUsername, "SaiMatKhau@999");
        assertTrue(wrongPw.statusCode() >= 400 && wrongPw.statusCode() < 500,
                "Sai mật khẩu phải trả 4xx nhưng nhận " + wrongPw.statusCode());

        tokenA = extractToken(assert2xx(loginUser(userAUsername, "Test@123456"), "Login User A").body());
        tokenB = extractToken(assert2xx(loginUser(userBUsername, "Test@123456"), "Login User B").body());
        assertNotNull(tokenA, "Không trích xuất được JWT cho User A");
        assertNotNull(tokenB, "Không trích xuất được JWT cho User B");

        promoteUserToAdmin(adminUsername);
        adminToken = extractToken(assert2xx(loginUser(adminUsername, "Test@123456"), "Login Admin").body());
        assertNotNull(adminToken, "Không trích xuất được JWT cho Admin");
    }

    // ==================== 3. HỒ SƠ & HEARTBEAT ONLINE ====================

    @Test
    @Order(3)
    @DisplayName("B3: Lấy hồ sơ cá nhân, gửi heartbeat trực tuyến và chặn User thường vào Admin API")
    void profileHeartbeatAndRoleGuard() throws Exception {
        var meRes = assert2xx(send("GET", "/api/users/me", null, tokenA), "GET /api/users/me");
        assertTrue(meRes.body().contains(userAUsername), "Hồ sơ trả về phải chứa username User A");

        assert2xx(send("POST", "/api/users/me/activity", "{}", tokenA), "Heartbeat User A");
        assert2xx(send("POST", "/api/users/me/activity", "{}", tokenB), "Heartbeat User B");

        var forbiddenAdmin = send("GET", "/api/admin/dashboard", null, tokenA);
        assertEquals(403, forbiddenAdmin.statusCode(),
                "User thường vào /api/admin/dashboard phải bị 403 nhưng nhận " + forbiddenAdmin.statusCode());
    }

    // ==================== 4. ĐĂNG TIN & ADMIN KIỂM DUYỆT ====================

    @Test
    @Order(4)
    @DisplayName("B4: Tạo 2 tin trao đổi khớp nhau (PENDING_APPROVAL) và Admin duyệt sang AVAILABLE")
    void createItemsAndAdminApprove() throws Exception {
        String itemAPayload = buildCreateItemJson(
                "Tai nghe Sony WH-1000XM4 " + runTag,
                "Tai nghe chống ồn còn rất mới, muốn đổi lấy bàn phím cơ",
                "Bàn phím cơ Keychron",
                categoryId
        );
        var resA = assert2xx(send("POST", "/api/items", itemAPayload, tokenA), "User A đăng tin");
        itemAId = extractFirstLong(resA.body(), "$.data.itemId", "$.data.id", "$.itemId", "$.id");

        String itemBPayload = buildCreateItemJson(
                "Bàn phím cơ Keychron K2 " + runTag,
                "Bàn phím cơ gõ êm, muốn đổi lấy tai nghe Sony chống ồn",
                "Tai nghe Sony",
                categoryId
        );
        var resB = assert2xx(send("POST", "/api/items", itemBPayload, tokenB), "User B đăng tin");
        itemBId = extractFirstLong(resB.body(), "$.data.itemId", "$.data.id", "$.itemId", "$.id");

        assertNotNull(itemAId, "Không lấy được itemAId từ response: " + resA.body());
        assertNotNull(itemBId, "Không lấy được itemBId từ response: " + resB.body());

        var mineA = assert2xx(send("GET", "/api/items/mine", null, tokenA), "GET /api/items/mine");
        assertTrue(mineA.body().contains("Tai nghe Sony"), "GET /api/items/mine phải chứa tin vừa đăng");

        String approvePayload = """
                { "status": "AVAILABLE" }
                """;
        assert2xx(send("PATCH", "/api/admin/listings/" + itemAId + "/status", approvePayload, adminToken),
                "Admin duyệt Item A");
        assert2xx(send("PATCH", "/api/admin/listings/" + itemBId + "/status", approvePayload, adminToken),
                "Admin duyệt Item B");
    }

    // ==================== 5. MATCHING & DEAL REQUEST / ACCEPT ====================

    @Test
    @Order(5)
    @DisplayName("B5: Tìm ứng viên Matching, User A gửi Deal và User B chấp nhận")
    void matchingAndDealFlow() throws Exception {
        assertNotNull(itemAId, "Thiếu itemAId từ bước 4");
        assertNotNull(itemBId, "Thiếu itemBId từ bước 4");

        String candidatesPayload = buildCandidatesJson(itemAId);
        assert2xx(send("POST", "/api/matching/candidates", candidatesPayload, tokenA),
                "POST /api/matching/candidates (payload=" + candidatesPayload + ")");

        String dealPayload = buildCreateDealJson(itemBId, itemAId);
        var createDealRes = assert2xx(send("POST", "/api/deals", dealPayload, tokenA),
                "User A gửi yêu cầu đổi món (payload=" + dealPayload + ")");
        dealId = extractFirstLong(createDealRes.body(), "$.data.dealId", "$.data.id", "$.dealId", "$.id");
        assertNotNull(dealId, "Không lấy được dealId từ response: " + createDealRes.body());

        assert2xx(send("GET", "/api/deals", null, tokenB), "User B xem danh sách deal");
        assert2xx(send("POST", "/api/deals/" + dealId + "/accept", "{}", tokenB), "User B chấp nhận deal");
    }

    // ==================== 6. HỘI THOẠI, CHAT & THÔNG BÁO ====================

    @Test
    @Order(6)
    @DisplayName("B6: Sau khi chấp nhận deal -> kiểm tra Conversation, nhắn tin tiếng Việt và Notification")
    void conversationChatAndNotificationFlow() throws Exception {
        var convRes = assert2xx(send("GET", "/api/conversations", null, tokenA),
                "User A lấy danh sách hội thoại");
        conversationId = extractFirstLong(convRes.body(),
                "$[0].conversationId", "$[0].id", "$.data[0].conversationId", "$.data[0].id");
        assertNotNull(conversationId, "Sau khi accept deal phải có conversation: " + convRes.body());

        String chatPayload = """
                { "content": "Chào bạn, cuối tuần mình hẹn trao đổi nhé!" }
                """;
        assert2xx(send("POST", "/api/conversations/" + conversationId + "/messages", chatPayload, tokenA),
                "User A gửi tin nhắn");

        var historyRes = assert2xx(
                send("GET", "/api/conversations/" + conversationId + "/messages", null, tokenB),
                "User B đọc lịch sử chat");
        assertTrue(historyRes.body().contains("cuối tuần mình hẹn trao đổi"),
                "Lịch sử chat phải lưu đúng tin nhắn tiếng Việt");

        var notiRes = assert2xx(send("GET", "/api/notifications", null, tokenB),
                "User B đọc thông báo");
        Long notificationId = extractFirstLong(notiRes.body(),
                "$[0].notificationId", "$[0].id", "$.data[0].notificationId", "$.data[0].id");
        if (notificationId != null) {
            assert2xx(send("POST", "/api/notifications/" + notificationId + "/read", "{}", tokenB),
                    "Đánh dấu thông báo đã đọc");
        }
    }

    // ==================== 7. QUẢN TRỊ ADMIN & XÓA TÀI KHOẢN ====================

    @Test
    @Order(7)
    @DisplayName("B7: Admin xem dashboard/accounts/listings và xóa vĩnh viễn 1 tài khoản test")
    void adminDashboardAndAccountDeletion() throws Exception {
        assert2xx(send("GET", "/api/admin/dashboard", null, adminToken), "GET /api/admin/dashboard");
        assert2xx(send("GET", "/api/admin/accounts", null, adminToken), "GET /api/admin/accounts");
        assert2xx(send("GET", "/api/admin/listings", null, adminToken), "GET /api/admin/listings");

        assert2xx(registerUser(disposableUsername, disposableUsername + "@tradehub.test", "Tài Khoản Xóa Thử"),
                "Đăng ký tài khoản phụ để xóa");
        disposableUserId = jdbcTemplate.queryForObject(
                "SELECT user_id FROM users WHERE username = ?", Long.class, disposableUsername);
        assertNotNull(disposableUserId);

        assert2xx(send("DELETE", "/api/admin/accounts/" + disposableUserId, null, adminToken),
                "Admin xóa tài khoản vĩnh viễn");

        Integer remaining = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE user_id = ?", Integer.class, disposableUserId);
        assertEquals(0, remaining, "Tài khoản sau khi xóa phải không còn trong bảng users");
    }

    // ==================== HELPER TỰ ĐỘNG KHỚP DTO ====================

    private String buildCandidatesJson(Long offeredItemId) {
        try {
            Class<?> dtoClass = Class.forName("com.nhomcu.exchange.backend.modules.matching.dto.MatchingQueryRequest");
            List<Field> fields = collectFields(dtoClass);
            List<String> entries = new ArrayList<>();
            boolean setItemId = false;

            for (Field f : fields) {
                String name = f.getName();
                String lower = name.toLowerCase();
                Class<?> type = f.getType();

                if (type == Long.class || type == long.class || type == Integer.class || type == int.class) {
                    if (lower.contains("offer") || lower.contains("myitem") || lower.contains("source")
                            || lower.contains("select") || lower.equals("itemid")) {
                        entries.add("\"" + name + "\": " + offeredItemId);
                        setItemId = true;
                    }
                } else if (Collection.class.isAssignableFrom(type)
                        && (lower.contains("offer") || lower.contains("item"))) {
                    entries.add("\"" + name + "\": [" + offeredItemId + "]");
                    setItemId = true;
                } else if (type == String.class) {
                    boolean excluded = lower.contains("cat") || lower.contains("city") || lower.contains("district")
                            || lower.contains("address") || lower.contains("location") || lower.contains("method")
                            || lower.contains("trade") || lower.contains("status") || lower.contains("sort");
                    boolean isSearchField = lower.contains("want") || lower.contains("need") || lower.contains("desir")
                            || lower.contains("find") || lower.contains("search") || lower.contains("query")
                            || lower.contains("key") || lower.contains("look") || lower.contains("target")
                            || lower.contains("text") || lower.contains("request") || lower.equals("q");
                    if (!excluded && isSearchField) {
                        entries.add("\"" + name + "\": \"Bàn phím\"");
                    }
                }
            }

            if (!setItemId) {
                for (Field f : fields) {
                    String lower = f.getName().toLowerCase();
                    Class<?> type = f.getType();
                    if ((type == Long.class || type == long.class) && lower.contains("item")) {
                        entries.add("\"" + f.getName() + "\": " + offeredItemId);
                        break;
                    }
                }
            }

            if (!entries.isEmpty()) {
                String json = "{" + String.join(", ", entries) + "}";
                System.out.println("[E2E AUTO DTO] MatchingQueryRequest -> " + json);
                return json;
            }
        } catch (Exception ex) {
            System.out.println("[E2E WARN] Không đọc được MatchingQueryRequest: " + ex.getMessage());
        }

        return """
                { "offeredItemId": %d, "keyword": "Bàn phím" }
                """.formatted(offeredItemId);
    }

    private String buildCreateDealJson(Long targetItemId, Long offeredItemId) {
        try {
            Class<?> controller = Class.forName("com.nhomcu.exchange.backend.modules.deal.controller.ExchangeDealController");
            Class<?> dtoClass = findRootPostBodyType(controller);
            if (dtoClass != null) {
                var fields = collectFields(dtoClass);
                System.out.println("[E2E AUTO DTO] " + dtoClass.getSimpleName() + " fields = "
                        + fields.stream().map(f -> f.getName() + ":" + f.getType().getSimpleName()).toList());

                Long receiverUserId = jdbcTemplate.queryForObject(
                        "SELECT user_id FROM users WHERE username = ?", Long.class, userBUsername);

                List<String> entries = new ArrayList<>();
                boolean hasTargetItem = false;

                for (Field f : fields) {
                    String name = f.getName();
                    String lower = name.toLowerCase();
                    Class<?> type = f.getType();

                    if (Collection.class.isAssignableFrom(type)
                            && (lower.contains("offer") || lower.contains("item"))) {
                        entries.add("\"" + name + "\": [" + offeredItemId + "]");
                    } else if ((Number.class.isAssignableFrom(type) || type == double.class || type == int.class || type == long.class)
                            && (lower.contains("cash") || lower.contains("topup"))) {
                        entries.add("\"" + name + "\": 0");
                    } else if (type == Long.class || type == long.class || type == Integer.class || type == int.class) {
                        if (lower.contains("offer") || lower.contains("my") || lower.contains("propos") || lower.contains("source")) {
                            entries.add("\"" + name + "\": " + offeredItemId);
                        } else if (lower.contains("item") || lower.contains("listing") || lower.contains("target")
                                || lower.contains("want") || lower.contains("desir")
                                || (lower.contains("request") && !lower.contains("requester"))) {
                            entries.add("\"" + name + "\": " + targetItemId);
                            hasTargetItem = true;
                        } else if (lower.contains("receiver") || lower.contains("partner") || lower.contains("owner")) {
                            entries.add("\"" + name + "\": " + receiverUserId);
                        }
                    } else if (type == String.class) {
                        if (lower.contains("direction")) {
                            entries.add("\"" + name + "\": \"NONE\"");
                        } else if (lower.contains("location")) {
                            entries.add("\"" + name + "\": \"Thủ Đức, TP.HCM\"");
                        } else if (lower.contains("note") || lower.contains("message")) {
                            entries.add("\"" + name + "\": \"Mình muốn đổi món này với bạn\"");
                        }
                    }
                }

                if (!hasTargetItem) {
                    for (Field f : fields) {
                        String name = f.getName();
                        String lower = name.toLowerCase();
                        Class<?> type = f.getType();
                        boolean isIntOrLong = type == Long.class || type == long.class || type == Integer.class || type == int.class;
                        boolean alreadyAdded = entries.stream().anyMatch(e -> e.startsWith("\"" + name + "\":"));
                        if (isIntOrLong && !alreadyAdded && !lower.contains("cash") && !lower.contains("topup")) {
                            entries.add("\"" + name + "\": " + targetItemId);
                            break;
                        }
                    }
                }

                if (!entries.isEmpty()) {
                    String json = "{" + String.join(", ", entries) + "}";
                    System.out.println("[E2E AUTO DTO] CreateDealRequest -> " + json);
                    return json;
                }
            }
        } catch (Exception ex) {
            System.out.println("[E2E WARN] Không đọc được CreateDeal DTO: " + ex.getMessage());
        }

        return """
                {
                  "targetItemId": %d,
                  "offeredItemIds": [%d],
                  "cashTopup": 0,
                  "topupDirection": "NONE",
                  "meetingLocation": "Thủ Đức, TP.HCM",
                  "note": "Mình muốn đổi món này với bạn"
                }
                """.formatted(targetItemId, offeredItemId);
    }

    private Class<?> findRootPostBodyType(Class<?> controllerClass) {
        for (Method method : controllerClass.getDeclaredMethods()) {
            PostMapping pm = method.getAnnotation(PostMapping.class);
            if (pm == null) {
                continue;
            }
            String[] paths = pm.value().length > 0 ? pm.value() : pm.path();
            boolean isRoot = paths.length == 0 || (paths.length == 1 && (paths[0].isEmpty() || paths[0].equals("/")));
            if (!isRoot) {
                continue;
            }
            for (Parameter param : method.getParameters()) {
                if (param.isAnnotationPresent(RequestBody.class)) {
                    return param.getType();
                }
            }
        }
        return null;
    }

    private List<Field> collectFields(Class<?> clazz) {
        List<Field> result = new ArrayList<>();
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) {
                    result.add(f);
                }
            }
        }
        return result;
    }

    // ==================== HELPER PAYLOAD CƠ BẢN ====================

    private HttpResponse<String> registerUser(String username, String email, String fullName) throws Exception {
        String json = """
                {
                  "username": "%s",
                  "email": "%s",
                  "password": "Test@123456",
                  "fullName": "%s"
                }
                """.formatted(username, email, fullName);
        return send("POST", "/api/auth/register", json, null);
    }

    private HttpResponse<String> loginUser(String username, String password) throws Exception {
        String json = """
                {
                  "username": "%s",
                  "password": "%s"
                }
                """.formatted(username, password);
        return send("POST", "/api/auth/login", json, null);
    }

    private String buildCreateItemJson(String title, String description, String exchangePreference, Long catId) {
        return """
                {
                  "categoryId": %d,
                  "preferredCategoryId": %d,
                  "title": "%s",
                  "description": "%s",
                  "brand": "Generic",
                  "conditionStatus": "USED_GOOD",
                  "estimatedValue": 1500000,
                  "exchangePreference": "%s",
                  "tradeMethod": "BOTH",
                  "address": "Khu Công Nghệ Cao",
                  "district": "Thủ Đức",
                  "city": "TP. Hồ Chí Minh"
                }
                """.formatted(catId, catId, title, description, exchangePreference);
    }

    // ==================== HELPER HTTP, JSON & DB ====================

    private HttpResponse<String> send(String method, String path, String jsonBody, String bearerToken) throws Exception {
        var builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json");

        if (bearerToken != null && !bearerToken.isBlank()) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }

        if (jsonBody != null) {
            builder.header("Content-Type", "application/json; charset=UTF-8");
            builder.method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }

        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> assert2xx(HttpResponse<String> response, String stepName) {
        assertTrue(response.statusCode() >= 200 && response.statusCode() < 300,
                stepName + " thất bại! HTTP " + response.statusCode() + " | Body: " + response.body());
        return response;
    }

    private String extractToken(String body) {
        return extractFirstString(body, "$.data.token", "$.data.accessToken", "$.data", "$.token", "$.accessToken");
    }

    private String extractFirstString(String json, String... paths) {
        for (String path : paths) {
            try {
                Object val = JsonPath.read(json, path);
                if (val instanceof String s && !s.isBlank()) {
                    return s;
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private Long extractFirstLong(String json, String... paths) {
        for (String path : paths) {
            try {
                Object val = JsonPath.read(json, path);
                if (val instanceof Number n) {
                    return n.longValue();
                }
                if (val instanceof String s && !s.isBlank()) {
                    return Long.parseLong(s.trim());
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private void ensureSeedDataForH2IfEmpty() {
        try {
            Integer roleCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM roles", Integer.class);
            if (roleCount != null && roleCount == 0) {
                jdbcTemplate.update("INSERT INTO roles (role_name) VALUES ('ROLE_USER')");
                jdbcTemplate.update("INSERT INTO roles (role_name) VALUES ('ROLE_ADMIN')");
            }
        } catch (Exception ignored) {
            try {
                jdbcTemplate.update("INSERT INTO roles (name) VALUES ('ROLE_USER')");
                jdbcTemplate.update("INSERT INTO roles (name) VALUES ('ROLE_ADMIN')");
            } catch (Exception ignoredAgain) {
            }
        }
    }

    private void promoteUserToAdmin(String username) {
        var roles = jdbcTemplate.queryForList("SELECT * FROM roles");
        Long adminRoleId = null;

        for (var row : roles) {
            boolean isAdminRow = row.values().stream()
                    .anyMatch(v -> v != null && "ROLE_ADMIN".equalsIgnoreCase(v.toString()));
            if (isAdminRow) {
                for (var entry : row.entrySet()) {
                    String col = entry.getKey().toLowerCase();
                    if ((col.equals("role_id") || col.equals("id")) && entry.getValue() instanceof Number n) {
                        adminRoleId = n.longValue();
                        break;
                    }
                }
            }
        }

        assertNotNull(adminRoleId, "Không tìm thấy ROLE_ADMIN trong bảng roles!");
        jdbcTemplate.update("UPDATE users SET role_id = ? WHERE username = ?", adminRoleId, username);
    }
}