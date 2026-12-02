package com.nhomcu.exchange.backend.modules.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.chat.model.ChatMessage;
import com.nhomcu.exchange.backend.modules.chat.model.Conversation;
import com.nhomcu.exchange.backend.modules.chat.repository.ChatMessageRepository;
import com.nhomcu.exchange.backend.modules.chat.repository.ConversationRepository;
import com.nhomcu.exchange.backend.modules.user.model.Role;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.service.AdminManagementService;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Transactional
class AdminAccountDeletionIntegrationTest extends BackendFlowIntegrationTestSupport {

    @Autowired private AdminManagementService adminManagementService;
    @Autowired private ConversationRepository conversationRepository;
    @Autowired private ChatMessageRepository chatMessageRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeAll
    void createUnmappedAccountRelationshipTables() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS reports (
                    report_id BIGINT PRIMARY KEY,
                    reporter_id BIGINT,
                    reported_user_id BIGINT,
                    reported_item_id BIGINT
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS reviews (
                    review_id BIGINT PRIMARY KEY,
                    deal_id BIGINT,
                    reviewer_id BIGINT,
                    reviewee_id BIGINT
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS favorites (
                    user_id BIGINT,
                    item_id BIGINT
                )
                """);
    }

    @Test
    void permanentlyDeletesAccountItemsConversationAndDealData() throws Exception {
        long dealId = createDeal();

        Conversation conversation = new Conversation();
        conversation.setUserLowId(Math.min(requester.getId(), receiver.getId()));
        conversation.setUserHighId(Math.max(requester.getId(), receiver.getId()));
        conversation = conversationRepository.saveAndFlush(conversation);

        ChatMessage message = new ChatMessage();
        message.setConversationId(conversation.getConversationId());
        message.setSenderId(requester.getId());
        message.setReceiverId(receiver.getId());
        message.setContent("Test message");
        chatMessageRepository.saveAndFlush(message);

        adminManagementService.deleteAccount(requester.getId(), "another-admin");
        userRepository.flush();

        assertEquals(0, count("SELECT COUNT(*) FROM users WHERE user_id = ?", requester.getId()));
        assertEquals(0, count("SELECT COUNT(*) FROM items WHERE user_id = ?", requester.getId()));
        assertEquals(0, count("SELECT COUNT(*) FROM chat_messages WHERE conversation_id = ?",
                conversation.getConversationId()));
        assertEquals(0, count("SELECT COUNT(*) FROM conversations WHERE conversation_id = ?",
                conversation.getConversationId()));
        assertEquals(0, count("SELECT COUNT(*) FROM exchange_deals WHERE deal_id = ?", dealId));
        assertEquals(0, count("SELECT COUNT(*) FROM exchange_offer_items WHERE deal_id = ?", dealId));
        assertEquals(0, count("SELECT COUNT(*) FROM notifications WHERE reference_id = ? AND type LIKE 'DEAL_%'",
                dealId));
        assertEquals(1, count("SELECT COUNT(*) FROM users WHERE user_id = ?", receiver.getId()));
    }

    @Test
    void preventsAdminFromDeletingTheirOwnAccount() {
        assertThrows(IllegalArgumentException.class,
                () -> adminManagementService.deleteAccount(requester.getId(), requester.getUsername()));

        assertEquals(1, count("SELECT COUNT(*) FROM users WHERE user_id = ?", requester.getId()));
    }

    @Test
    void preventsDeletingTheLastAdministrator() {
        Role adminRole = new Role();
        ReflectionTestUtils.setField(adminRole, "roleName", "ROLE_ADMIN");
        ReflectionTestUtils.setField(adminRole, "description", "Admin test role");
        adminRole = roleRepository.saveAndFlush(adminRole);
        var administrator = createAdministrator(adminRole);
        administrator = userRepository.saveAndFlush(administrator);

        Long administratorId = administrator.getId();
        assertThrows(IllegalArgumentException.class,
                () -> adminManagementService.deleteAccount(administratorId, "another-admin"));

        assertEquals(1, count("SELECT COUNT(*) FROM users WHERE user_id = ?", administratorId));
    }

    private long count(String sql, Object parameter) {
        return jdbcTemplate.queryForObject(sql, Long.class, parameter);
    }

    private User createAdministrator(Role role) {
        User administrator = new User(
                "deletion_admin", "not-used", "deletion_admin@example.test", "Deletion admin");
        administrator.setRole(role);
        administrator.setIsActive(true);
        administrator.setCity("Hà Nội");
        return administrator;
    }
}
