package com.nhomcu.exchange.backend.modules.user.service;

import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.item.service.ItemImageService;
import com.nhomcu.exchange.backend.modules.user.dto.AdminAccountResponse;
import com.nhomcu.exchange.backend.modules.user.dto.AdminDashboardResponse;
import com.nhomcu.exchange.backend.modules.user.model.Role;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.RoleRepository;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@Service
public class AdminManagementService {

    // Ngưỡng 90 giây dùng để thống kê tài khoản đang trực tuyến.
    private static final long ONLINE_WINDOW_SECONDS = 90;
    private static final Logger logger = LoggerFactory.getLogger(AdminManagementService.class);
    private static final String AFFECTED_DEALS = """
            SELECT d.deal_id
            FROM exchange_deals d
            WHERE d.requester_id = :userId
               OR d.receiver_id = :userId
               OR d.target_item_id IN (SELECT item_id FROM items WHERE user_id = :userId)
               OR EXISTS (
                    SELECT 1
                    FROM exchange_offer_items offer
                    JOIN items offered ON offered.item_id = offer.offered_item_id
                    WHERE offer.deal_id = d.deal_id AND offered.user_id = :userId
               )
            """;
    private static final String AFFECTED_CONVERSATIONS = """
            SELECT conversation_id
            FROM conversations
            WHERE user_low_id = :userId OR user_high_id = :userId
            """;

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final ItemRepository itemRepository;
    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final ProfileMediaService profileMediaService;
    private final ItemImageService itemImageService;

    public AdminManagementService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            ItemRepository itemRepository,
            NamedParameterJdbcTemplate jdbcTemplate,
            ProfileMediaService profileMediaService,
            ItemImageService itemImageService
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.itemRepository = itemRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.profileMediaService = profileMediaService;
        this.itemImageService = itemImageService;
    }

    /** Tổng hợp số tài khoản, tin đăng, tin chờ duyệt và người đang trực tuyến. */
    @Transactional(readOnly = true)
    public AdminDashboardResponse getDashboard() {
        long listingCount = itemRepository.count();
        LocalDateTime now = LocalDateTime.now();
        return new AdminDashboardResponse(
                userRepository.count(),
                userRepository.countByIsActiveTrueAndLastActivityAtAfter(
                        now.minusSeconds(ONLINE_WINDOW_SECONDS)),
                userRepository.countByRoleRoleName("ROLE_ADMIN"),
                listingCount,
                itemRepository.countByStatus("AVAILABLE"),
                itemRepository.countByStatus("PENDING_APPROVAL")
        );
    }

    /** Lấy danh sách tài khoản theo thứ tự tạo mới nhất để quản trị. */
    @Transactional(readOnly = true)
    public List<AdminAccountResponse> getAccounts() {
        return userRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(this::toAccountResponse)
                .toList();
    }

    /** Cập nhật vai trò và bảo vệ quản trị viên cuối cùng khỏi bị hạ quyền. */
    @Transactional
    public AdminAccountResponse updateRole(Long accountId, String roleName, String adminUsername) {
        User account = findAccount(accountId);
        if (account.getUsername().equals(adminUsername) && !"ROLE_ADMIN".equals(roleName)) {
            throw new IllegalArgumentException("Bạn không thể tự hạ quyền quản trị viên của mình.");
        }
        if ("ROLE_ADMIN".equals(account.getRole().getRoleName())
                && !"ROLE_ADMIN".equals(roleName)
                && userRepository.countByRoleRoleName("ROLE_ADMIN") <= 1) {
            throw new IllegalArgumentException("Không thể hạ quyền của quản trị viên cuối cùng.");
        }
        Role role = roleRepository.findByRoleName(roleName)
                .orElseThrow(() -> new IllegalArgumentException("Vai trò không tồn tại."));
        account.setRole(role);
        account.setUpdatedAt(LocalDateTime.now());
        return toAccountResponse(userRepository.save(account));
    }

    /** Kích hoạt hoặc vô hiệu hóa tài khoản, có kiểm tra an toàn cho quản trị viên. */
    @Transactional
    public AdminAccountResponse updateAccountStatus(Long accountId, boolean active, String adminUsername) {
        User account = findAccount(accountId);
        if (!active && account.getUsername().equals(adminUsername)) {
            throw new IllegalArgumentException("Bạn không thể tự vô hiệu hóa tài khoản quản trị của mình.");
        }
        if (!active
                && "ROLE_ADMIN".equals(account.getRole().getRoleName())
                && userRepository.countByRoleRoleNameAndIsActiveTrue("ROLE_ADMIN") <= 1) {
            throw new IllegalArgumentException("Không thể vô hiệu hóa quản trị viên đang hoạt động cuối cùng.");
        }
        account.setIsActive(active);
        account.setUpdatedAt(LocalDateTime.now());
        return toAccountResponse(userRepository.save(account));
    }

    /** Xóa vĩnh viễn tài khoản cùng dữ liệu liên quan sau các ràng buộc bảo vệ. */
    @Transactional
    public void deleteAccount(Long accountId, String adminUsername) {
        User account = findAccount(accountId);
        if (account.getUsername().equals(adminUsername)) {
            throw new IllegalArgumentException("Bạn không thể tự xóa tài khoản quản trị của mình.");
        }
        if ("ROLE_ADMIN".equals(account.getRole().getRoleName())
                && userRepository.countByRoleRoleName("ROLE_ADMIN") <= 1) {
            throw new IllegalArgumentException("Không thể xóa quản trị viên cuối cùng.");
        }
        if ("ROLE_ADMIN".equals(account.getRole().getRoleName())
                && Boolean.TRUE.equals(account.getIsActive())
                && userRepository.countByRoleRoleNameAndIsActiveTrue("ROLE_ADMIN") <= 1) {
            throw new IllegalArgumentException("Không thể xóa quản trị viên đang hoạt động cuối cùng.");
        }

        Long userId = account.getId();
        List<Long> itemIds = jdbcTemplate.queryForList(
                "SELECT item_id FROM items WHERE user_id = :userId",
                new MapSqlParameterSource("userId", userId),
                Long.class
        );
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("email", account.getEmail());

        delete("DELETE FROM chat_messages WHERE sender_id = :userId OR receiver_id = :userId "
                + "OR conversation_id IN (" + AFFECTED_CONVERSATIONS + ") "
                + "OR deal_id IN (" + AFFECTED_DEALS + ")", parameters);
        delete("DELETE FROM match_requests WHERE requester_user_id = :userId "
                + "OR offered_item_id IN (SELECT item_id FROM items WHERE user_id = :userId) "
                + "OR requested_item_id IN (SELECT item_id FROM items WHERE user_id = :userId) "
                + "OR conversation_id IN (" + AFFECTED_CONVERSATIONS + ")", parameters);
        delete("DELETE FROM reports WHERE reporter_id = :userId OR reported_user_id = :userId "
                + "OR reported_item_id IN (SELECT item_id FROM items WHERE user_id = :userId)", parameters);
        delete("DELETE FROM reviews WHERE reviewer_id = :userId OR reviewee_id = :userId "
                + "OR deal_id IN (" + AFFECTED_DEALS + ")", parameters);
        delete("DELETE FROM notifications WHERE user_id = :userId "
                + "OR (type LIKE 'DEAL_%' AND reference_id IN (" + AFFECTED_DEALS + ")) "
                + "OR (type = 'NEW_MESSAGE' AND reference_id IN (" + AFFECTED_CONVERSATIONS + "))",
                parameters);
        delete("DELETE FROM exchange_offer_items WHERE deal_id IN (" + AFFECTED_DEALS + ") "
                + "OR offered_item_id IN (SELECT item_id FROM items WHERE user_id = :userId)", parameters);
        delete("DELETE FROM exchange_deals WHERE deal_id IN (" + AFFECTED_DEALS + ")", parameters);
        delete("DELETE FROM matching_swipes WHERE swiper_user_id = :userId "
                + "OR offered_item_id IN (SELECT item_id FROM items WHERE user_id = :userId) "
                + "OR target_item_id IN (SELECT item_id FROM items WHERE user_id = :userId)", parameters);
        delete("DELETE FROM favorites WHERE user_id = :userId "
                + "OR item_id IN (SELECT item_id FROM items WHERE user_id = :userId)", parameters);
        delete("DELETE FROM conversations WHERE user_low_id = :userId OR user_high_id = :userId", parameters);
        delete("DELETE FROM item_images WHERE item_id IN (SELECT item_id FROM items WHERE user_id = :userId)",
                parameters);
        delete("DELETE FROM items WHERE user_id = :userId", parameters);
        delete("DELETE FROM password_reset_codes WHERE LOWER(email) = LOWER(:email)", parameters);
        userRepository.delete(account);
        cleanUploadedFilesAfterCommit(userId, itemIds);
    }

    @Transactional
    public Item updateListingStatus(Long itemId, String status) {
        Item item = itemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tin đăng."));
        if ("TRADING".equalsIgnoreCase(item.getStatus())
                || "EXCHANGED".equalsIgnoreCase(item.getStatus())) {
            throw new IllegalArgumentException("Không thể đổi trạng thái tin đăng đang giao dịch hoặc đã trao đổi.");
        }
        item.setStatus(status);
        return itemRepository.save(item);
    }

    @Transactional(readOnly = true)
    public List<Item> getListings() {
        return itemRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    private User findAccount(Long accountId) {
        return userRepository.findById(accountId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
    }

    private void delete(String sql, MapSqlParameterSource parameters) {
        jdbcTemplate.update(sql, parameters);
    }

    private void cleanUploadedFilesAfterCommit(Long userId, List<Long> itemIds) {
        Runnable cleanup = () -> {
            try {
                profileMediaService.deleteUserFiles(userId);
            } catch (RuntimeException exception) {
                logger.error("Account {} was deleted, but profile files could not be removed.", userId, exception);
            }
            try {
                itemImageService.deleteItemFiles(itemIds);
            } catch (RuntimeException exception) {
                logger.error("Account {} was deleted, but item image files could not be removed.", userId, exception);
            }
        };
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            cleanup.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                cleanup.run();
            }
        });
    }

    private AdminAccountResponse toAccountResponse(User user) {
        LocalDateTime lastActivityAt = user.getLastActivityAt();
        return new AdminAccountResponse(
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                user.getEmail(),
                user.getRole() != null ? user.getRole().getRoleName() : "ROLE_USER",
                Boolean.TRUE.equals(user.getIsActive()),
                Boolean.TRUE.equals(user.getIsActive())
                        && lastActivityAt != null
                        && lastActivityAt.isAfter(LocalDateTime.now().minusSeconds(ONLINE_WINDOW_SECONDS)),
                lastActivityAt,
                user.getCreatedAt()
        );
    }
}
