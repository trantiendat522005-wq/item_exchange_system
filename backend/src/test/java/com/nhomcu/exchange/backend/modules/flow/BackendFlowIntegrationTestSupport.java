package com.nhomcu.exchange.backend.modules.flow;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nhomcu.exchange.backend.modules.deal.repository.ExchangeDealRepository;
import com.nhomcu.exchange.backend.modules.deal.repository.ExchangeOfferItemRepository;
import com.nhomcu.exchange.backend.modules.item.model.Category;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.CategoryRepository;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.notification.repository.NotificationRepository;
import com.nhomcu.exchange.backend.security.JwtTokenUtils;
import com.nhomcu.exchange.backend.modules.user.model.Role;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.RoleRepository;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:backend-flow;MODE=MSSQLServer;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.sql.init.mode=never"
})
@AutoConfigureMockMvc
@Transactional
abstract class BackendFlowIntegrationTestSupport {

    @Autowired protected MockMvc mockMvc;
    protected final ObjectMapper objectMapper = new ObjectMapper();
    @Autowired protected UserRepository userRepository;
    @Autowired protected RoleRepository roleRepository;
    @Autowired protected CategoryRepository categoryRepository;
    @Autowired protected ItemRepository itemRepository;
    @Autowired protected ExchangeDealRepository dealRepository;
    @Autowired protected ExchangeOfferItemRepository offerItemRepository;
    @Autowired protected NotificationRepository notificationRepository;
    @Autowired protected JwtTokenUtils jwtTokenUtils;

    protected User requester;
    protected User receiver;
    protected Item offeredItem;
    protected Item requestedItem;

    @BeforeEach
    void seedCompatibleUsersAndItems() {
        Role role = new Role();
        ReflectionTestUtils.setField(role, "roleName", "USER");
        ReflectionTestUtils.setField(role, "description", "Integration test role");
        role = roleRepository.saveAndFlush(role);

        requester = createTestUser("requester", role);
        receiver = createTestUser("receiver", role);
        requester = userRepository.saveAndFlush(requester);
        receiver = userRepository.saveAndFlush(receiver);

        Category category = new Category();
        category.setCategoryName("Đồ điện tử");
        category.setSlug("electronics-" + UUID.randomUUID());
        category = categoryRepository.saveAndFlush(category);

        offeredItem = item(requester, category, "Tai nghe", "Bàn phím");
        requestedItem = item(receiver, category, "Bàn phím", "Tai nghe");
        offeredItem = itemRepository.saveAndFlush(offeredItem);
        requestedItem = itemRepository.saveAndFlush(requestedItem);
    }

    protected long createDeal() throws Exception {
        String requestBody = objectMapper.writeValueAsString(
                new CreateDealBody(offeredItem.getItemId(), requestedItem.getItemId(), "Test exchange"));
        String response = mockMvc.perform(post("/api/deals")
                        .header("Authorization", "Bearer "
                                + jwtTokenUtils.generateToken(requester.getUsername()))
                        .contentType("application/json")
                        .content(requestBody))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode dealId = objectMapper.readTree(response).path("data").path("dealId");
        if (dealId.isMissingNode() || !dealId.canConvertToLong()) {
            throw new AssertionError("Create-deal response did not contain a numeric dealId");
        }
        return dealId.asLong();
    }

    private User createTestUser(String username, Role role) {
        User user = new User(username, "not-used", username + "@example.test", username);
        user.setRole(role);
        user.setIsActive(true);
        user.setCity("Hà Nội");
        user.setDistrict("Cầu Giấy");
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
        item.setCity("Hà Nội");
        item.setDistrict("Cầu Giấy");
        item.setStatus("AVAILABLE");
        return item;
    }

    private record CreateDealBody(Long offeredItemId, Long requestedItemId, String note) {}
}
