package com.nhomcu.exchange.backend.modules.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.util.ReflectionTestUtils;

import com.nhomcu.exchange.backend.modules.item.model.Category;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.CategoryRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.user.model.Role;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.RoleRepository;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;
import com.nhomcu.exchange.backend.security.JwtTokenUtils;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:deal-http;MODE=MSSQLServer;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
                "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.jpa.show-sql=false",
                "spring.sql.init.mode=never"
        })
class DealJwtHttpIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private JwtTokenUtils jwtTokenUtils;

    @Test
    void authenticatedHttpRequestCanCreateDealAndValidationErrorKeepsItsStatus() throws Exception {
        String suffix = UUID.randomUUID().toString();
        Role role = new Role();
        ReflectionTestUtils.setField(role, "roleName", "USER");
        ReflectionTestUtils.setField(role, "description", "HTTP integration test role");
        role = roleRepository.saveAndFlush(role);

        User requester = user("http-requester-" + suffix, role);
        User receiver = user("http-receiver-" + suffix, role);
        requester = userRepository.saveAndFlush(requester);
        receiver = userRepository.saveAndFlush(receiver);

        Category category = new Category();
        category.setCategoryName("Đồ điện tử");
        category.setSlug("http-auth-" + suffix);
        category = categoryRepository.saveAndFlush(category);
        Item offered = item(requester, category, "Chuột không dây", "Bàn phím");
        Item target = item(receiver, category, "Bàn phím cơ Keychron K2", "Chuột không dây");
        offered = itemRepository.saveAndFlush(offered);
        target = itemRepository.saveAndFlush(target);

        String baseUrl = "http://localhost:" + port;
        String authorization = "Bearer " + jwtTokenUtils.generateToken(requester.getUsername());
        HttpClient client = HttpClient.newHttpClient();

        HttpResponse<String> profileResponse = client.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/api/users/me"))
                        .header("Authorization", authorization)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> invalidDealResponse = client.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/api/deals"))
                        .header("Authorization", authorization)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> dealResponse = client.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/api/deals"))
                        .header("Authorization", authorization)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(
                                "{\"offeredItemId\":" + offered.getItemId()
                                        + ",\"requestedItemId\":" + target.getItemId() + "}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, profileResponse.statusCode());
        assertEquals(400, invalidDealResponse.statusCode(), invalidDealResponse.body());
        assertEquals(200, dealResponse.statusCode(), dealResponse.body());
    }

    private User user(String username, Role role) {
        User user = new User(username, "not-used", username + "@example.test", username);
        user.setRole(role);
        user.setIsActive(true);
        return user;
    }

    private Item item(User owner, Category category, String title, String wanted) {
        Item item = new Item();
        item.setUserId(owner.getId());
        item.setCategoryId(category.getCategoryId());
        item.setTitle(title);
        item.setSlug(title.toLowerCase().replace(' ', '-') + "-" + UUID.randomUUID());
        item.setDescription("");
        item.setExchangePreference(wanted);
        item.setEstimatedValue(BigDecimal.valueOf(100_000));
        item.setConditionStatus("USED_GOOD");
        item.setTradeMethod("BOTH");
        item.setCity("Hồ Chí Minh");
        item.setDistrict("Quận 1");
        item.setStatus("AVAILABLE");
        return item;
    }
}
