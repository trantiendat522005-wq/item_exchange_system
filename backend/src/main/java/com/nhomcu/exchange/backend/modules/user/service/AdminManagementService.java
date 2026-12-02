package com.nhomcu.exchange.backend.modules.user.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.ItemRepository;
import com.nhomcu.exchange.backend.modules.user.dto.AdminAccountResponse;
import com.nhomcu.exchange.backend.modules.user.dto.AdminDashboardResponse;
import com.nhomcu.exchange.backend.modules.user.model.Role;
import com.nhomcu.exchange.backend.modules.user.model.User;
import com.nhomcu.exchange.backend.modules.user.repository.RoleRepository;
import com.nhomcu.exchange.backend.modules.user.repository.UserRepository;

@Service
public class AdminManagementService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final ItemRepository itemRepository;

    public AdminManagementService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            ItemRepository itemRepository
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.itemRepository = itemRepository;
    }

    @Transactional(readOnly = true)
    public AdminDashboardResponse getDashboard() {
        long listingCount = itemRepository.count();
        return new AdminDashboardResponse(
                userRepository.count(),
                userRepository.countByIsActiveTrue(),
                userRepository.countByRoleRoleName("ROLE_ADMIN"),
                listingCount,
                itemRepository.countByStatus("AVAILABLE"),
                itemRepository.countByStatus("PENDING_APPROVAL")
        );
    }

    @Transactional(readOnly = true)
    public List<AdminAccountResponse> getAccounts() {
        return userRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(this::toAccountResponse)
                .toList();
    }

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

    private AdminAccountResponse toAccountResponse(User user) {
        return new AdminAccountResponse(
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                user.getEmail(),
                user.getRole() != null ? user.getRole().getRoleName() : "ROLE_USER",
                Boolean.TRUE.equals(user.getIsActive()),
                user.getCreatedAt()
        );
    }
}
