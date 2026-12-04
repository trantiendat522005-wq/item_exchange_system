package com.nhomcu.exchange.backend.suite;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.nhomcu.exchange.backend.modules.user.model.Role;
import com.nhomcu.exchange.backend.modules.user.model.User;

import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Table;
import jakarta.persistence.metamodel.EntityType;

@SpringBootTest
@DisplayName("2. Schema & PostgreSQL Audit - Quét 100% Entity và kiểm tra ánh xạ DB")
class PostgresCompatibilityAuditTest {

    private static final List<String> SQL_SERVER_ONLY_TYPES = List.of(
            "nvarchar", "ntext", "datetime2", "smalldatetime",
            "uniqueidentifier", "money", "smallmoney", "image", "bit"
    );

    @Autowired
    private DataSource dataSource;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    @DisplayName("Kết nối DataSource thành công và in thông tin hệ quản trị DB")
    void databaseConnectionHealthCheck() throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            assertFalse(conn.isClosed(), "Kết nối database không được ở trạng thái đóng");
            DatabaseMetaData meta = conn.getMetaData();
            System.out.printf("[AUDIT DB] Product=%s | Version=%s | URL=%s%n",
                    meta.getDatabaseProductName(),
                    meta.getDatabaseProductVersion(),
                    meta.getURL());
        }
    }

    @Test
    @DisplayName("Quét toàn bộ @Entity: không còn sót dbo., NVARCHAR, DATETIME2, BIT hoặc @Nationalized")
    void noSqlServerSpecificAnnotationsRemaining() {
        Set<EntityType<?>> entities = entityManagerFactory.getMetamodel().getEntities();
        assertFalse(entities.isEmpty(), "Không tìm thấy Entity JPA nào trong dự án");

        List<String> violations = new ArrayList<>();

        for (EntityType<?> entityType : entities) {
            Class<?> javaType = entityType.getJavaType();

            Table table = javaType.getAnnotation(Table.class);
            if (table != null && "dbo".equalsIgnoreCase(table.schema())) {
                violations.add(javaType.getSimpleName() + ": @Table vẫn còn schema=\"dbo\"");
            }

            for (Class<?> c = javaType; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    for (Annotation ann : field.getAnnotations()) {
                        if ("org.hibernate.annotations.Nationalized".equals(ann.annotationType().getName())) {
                            violations.add(javaType.getSimpleName() + "." + field.getName()
                                    + ": vẫn còn @Nationalized của SQL Server");
                        }
                    }

                    Column col = field.getAnnotation(Column.class);
                    if (col != null && col.columnDefinition() != null && !col.columnDefinition().isBlank()) {
                        String defLower = col.columnDefinition().toLowerCase();
                        for (String forbidden : SQL_SERVER_ONLY_TYPES) {
                            if (defLower.matches(".*\\b" + forbidden + "\\b.*")) {
                                violations.add(javaType.getSimpleName() + "." + field.getName()
                                        + ": columnDefinition=\"" + col.columnDefinition() + "\" dính kiểu SQL Server");
                            }
                        }
                    }
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "Phát hiện cấu hình SQL Server còn sót:\n - " + String.join("\n - ", violations));
    }

    @Test
    @DisplayName("Truy vấn SELECT COUNT trên 100% bảng Entity để kiểm tra ánh xạ cột/kiểu dữ liệu")
    void allMappedEntitiesCanBeQueried() {
        Set<EntityType<?>> entities = entityManagerFactory.getMetamodel().getEntities();
        List<String> failedEntities = new ArrayList<>();

        for (EntityType<?> entityType : entities) {
            String entityName = entityType.getName();
            try {
                Long count = entityManager
                        .createQuery("SELECT COUNT(e) FROM " + entityName + " e", Long.class)
                        .getSingleResult();
                assertNotNull(count);
                assertTrue(count >= 0);
            } catch (Exception ex) {
                failedEntities.add(entityName + " -> " + ex.getMessage());
            }
        }

        assertTrue(failedEntities.isEmpty(),
                "Các Entity bị lỗi ánh xạ bảng/cột trên DB:\n - " + String.join("\n - ", failedEntities));
    }

    @Test
    @Transactional
    @DisplayName("Ghi thử User tiếng Việt có dấu (và tự rollback) để kiểm tra ràng buộc NOT NULL/UTF-8")
    void persistUnicodeUserAndRollback() {
        List<Role> roles = entityManager.createQuery("SELECT r FROM Role r", Role.class)
                .setMaxResults(1)
                .getResultList();

        if (roles.isEmpty()) {
            System.out.println("[AUDIT SKIP] Bảng roles hiện đang trống — cần seed ROLE_USER trước khi chạy production.");
            return;
        }

        String suffix = String.valueOf(System.nanoTime());
        User user = new User(
                "audit_user_" + suffix,
                "$2a$10$dummyBcryptHashForAuditTestOnly1234567890123456789012",
                "audit_" + suffix + "@tradehub.test",
                "Trần Hữu Đạt - Kiểm Thử UTF-8"
        );
        user.setBio("Kiểm tra lưu cột TEXT tiếng Việt có dấu trên PostgreSQL");
        user.setRole(roles.get(0));

        entityManager.persist(user);
        entityManager.flush();

        assertNotNull(user.getId(), "User phải tự sinh user_id sau khi flush");
        assertNotNull(user.getCreatedAt(), "User.created_at phải có giá trị sau khi flush");
        assertEquals("Trần Hữu Đạt - Kiểm Thử UTF-8", user.getFullName());
    }
}