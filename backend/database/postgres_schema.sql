/*
    TRADEHUB - CƠ SỞ DỮ LIỆU POSTGRESQL
    Tương thích PostgreSQL 14+ (bao gồm Neon).

    Tập lệnh này tạo các đối tượng còn thiếu và giữ nguyên dữ liệu hiện có.
    Tập lệnh không xóa bảng hoặc các dòng dữ liệu hiện tại.

    Các bảng của ứng dụng:
      roles, users, categories, items, item_images,
      matching_swipes, favorites, exchange_deals,
      exchange_offer_items, conversations, match_requests,
      reviews, chat_messages, notifications, reports,
      password_reset_codes.
*/

CREATE SCHEMA IF NOT EXISTS public;
SET search_path TO public;

/* ================================================================
   1. ROLES
   Table: roles
   ================================================================ */
CREATE TABLE IF NOT EXISTS roles
(
    role_id     SERIAL NOT NULL,
    role_name   VARCHAR(50) NOT NULL,
    description VARCHAR(255) NULL,

    CONSTRAINT PK_roles
        PRIMARY KEY (role_id),
    CONSTRAINT UQ_roles_role_name
        UNIQUE (role_name)
);

/* ================================================================
   2. USERS
   Table: users
   ================================================================ */
CREATE TABLE IF NOT EXISTS users
(
    user_id          BIGSERIAL NOT NULL,
    username         VARCHAR(255) NOT NULL,
    password_hash    VARCHAR(255) NOT NULL,
    full_name        VARCHAR(255) NULL,
    email            VARCHAR(255) NOT NULL,
    phone_number     VARCHAR(15) NULL,
    avatar_url       VARCHAR(500) NULL,
    cover_image_url  VARCHAR(500) NULL,
    bio              TEXT NULL,
    address          VARCHAR(255) NULL,
    district         VARCHAR(100) NULL,
    city             VARCHAR(100) NULL,
    reputation_score NUMERIC(3,2) NOT NULL
        DEFAULT 5.00,
    total_exchanges  INTEGER NOT NULL
        DEFAULT 0,
    is_verified      BOOLEAN NOT NULL
        DEFAULT FALSE,
    is_active        BOOLEAN NOT NULL
        DEFAULT TRUE,
    role_id          INTEGER NOT NULL,
    last_activity_at TIMESTAMPTZ NULL,
    created_at       TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_users
        PRIMARY KEY (user_id),
    CONSTRAINT UQ_users_username
        UNIQUE (username),
    CONSTRAINT UQ_users_email
        UNIQUE (email),
    CONSTRAINT CK_users_reputation_score
        CHECK (reputation_score BETWEEN 0.00 AND 5.00),
    CONSTRAINT CK_users_total_exchanges
        CHECK (total_exchanges >= 0),
    CONSTRAINT FK_users_roles
        FOREIGN KEY (role_id) REFERENCES roles (role_id)
);

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS cover_image_url VARCHAR(500) NULL,
    ADD COLUMN IF NOT EXISTS last_activity_at TIMESTAMPTZ NULL;

CREATE UNIQUE INDEX IF NOT EXISTS UX_users_phone_number
    ON users (phone_number)
    WHERE phone_number IS NOT NULL;

CREATE TABLE IF NOT EXISTS password_reset_codes
(
    reset_id   BIGSERIAL NOT NULL,
    email      VARCHAR(255) NOT NULL,
    code_hash  VARCHAR(100) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used       BOOLEAN NOT NULL
        DEFAULT FALSE,

    CONSTRAINT PK_password_reset_codes
        PRIMARY KEY (reset_id),
    CONSTRAINT UQ_password_reset_codes_email
        UNIQUE (email)
);

/* ================================================================
   3. CATEGORIES
   Table: categories
   ================================================================ */
CREATE TABLE IF NOT EXISTS categories
(
    category_id   SERIAL NOT NULL,
    parent_id     INTEGER NULL,
    category_name VARCHAR(100) NOT NULL,
    slug          VARCHAR(120) NOT NULL,
    icon_url      VARCHAR(500) NULL,
    is_active     BOOLEAN NOT NULL
        DEFAULT TRUE,

    CONSTRAINT PK_categories
        PRIMARY KEY (category_id),
    CONSTRAINT UQ_categories_slug
        UNIQUE (slug),
    CONSTRAINT FK_categories_parent
        FOREIGN KEY (parent_id) REFERENCES categories (category_id)
);

/* ================================================================
   4. ITEMS
   Table: items
   ================================================================ */
CREATE TABLE IF NOT EXISTS items
(
    item_id               BIGSERIAL NOT NULL,
    user_id               BIGINT NOT NULL,
    category_id           INTEGER NOT NULL,
    title                 VARCHAR(200) NOT NULL,
    slug                  VARCHAR(220) NOT NULL,
    description           TEXT NOT NULL,
    brand                 VARCHAR(100) NULL,
    condition_status      VARCHAR(20) NOT NULL
        DEFAULT 'USED_GOOD',
    estimated_value       NUMERIC(12,2) NOT NULL
        DEFAULT 0.00,
    exchange_preference   TEXT NULL,
    preferred_category_id INTEGER NULL,
    trade_method          VARCHAR(20) NULL
        DEFAULT 'BOTH',
    address               VARCHAR(255) NULL,
    district              VARCHAR(100) NULL,
    city                  VARCHAR(100) NOT NULL,
    view_count            INTEGER NOT NULL
        DEFAULT 0,
    status                VARCHAR(25) NOT NULL
        DEFAULT 'AVAILABLE',
    created_at            TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_items
        PRIMARY KEY (item_id),
    CONSTRAINT UQ_items_slug
        UNIQUE (slug),
    CONSTRAINT CK_items_condition_status
        CHECK (condition_status IN
            ('NEW', 'LIKE_NEW', 'USED_GOOD', 'USED_FAIR', 'USED', 'OLD')),
    CONSTRAINT CK_items_estimated_value
        CHECK (estimated_value >= 0.00),
    CONSTRAINT CK_items_trade_method
        CHECK (trade_method IS NULL OR trade_method IN
            ('BOTH', 'EXCHANGE', 'SELL', 'SHIPPING', 'DIRECT')),
    CONSTRAINT CK_items_view_count
        CHECK (view_count >= 0),
    CONSTRAINT CK_items_status
        CHECK (status IN
            ('PENDING_APPROVAL', 'AVAILABLE', 'TRADING',
             'EXCHANGED', 'HIDDEN', 'REJECTED')),
    CONSTRAINT FK_items_users
        FOREIGN KEY (user_id) REFERENCES users (user_id)
            ON DELETE CASCADE,
    CONSTRAINT FK_items_categories
        FOREIGN KEY (category_id) REFERENCES categories (category_id),
    CONSTRAINT FK_items_preferred_categories
        FOREIGN KEY (preferred_category_id)
            REFERENCES categories (category_id)
);

ALTER TABLE items
    DROP CONSTRAINT IF EXISTS CK_items_trade_method;

ALTER TABLE items
    ADD CONSTRAINT CK_items_trade_method
    CHECK
    (
        trade_method IS NULL OR trade_method IN
        ('BOTH', 'EXCHANGE', 'SELL', 'SHIPPING', 'DIRECT')
    );

/* ================================================================
   5. ITEM IMAGES
   Table: item_images
   ================================================================ */
CREATE TABLE IF NOT EXISTS item_images
(
    image_id      BIGSERIAL NOT NULL,
    item_id       BIGINT NOT NULL,
    image_url     VARCHAR(500) NOT NULL,
    is_thumbnail  BOOLEAN NOT NULL
        DEFAULT FALSE,
    display_order INTEGER NOT NULL
        DEFAULT 1,
    created_at    TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_item_images
        PRIMARY KEY (image_id),
    CONSTRAINT FK_item_images_items
        FOREIGN KEY (item_id) REFERENCES items (item_id)
            ON DELETE CASCADE,
    CONSTRAINT CK_item_images_display_order
        CHECK (display_order >= 0)
);

/* ================================================================
   6. MATCHING SWIPES
   Table: matching_swipes
   ================================================================ */
CREATE TABLE IF NOT EXISTS matching_swipes
(
    swipe_id            BIGSERIAL NOT NULL,
    swiper_user_id      BIGINT NOT NULL,
    target_item_id      BIGINT NOT NULL,
    offered_item_id     BIGINT NULL,
    wanted_item_keyword VARCHAR(500) NULL,
    direction           VARCHAR(10) NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_matching_swipes
        PRIMARY KEY (swipe_id),
    CONSTRAINT UQ_matching_swiper_target
        UNIQUE (swiper_user_id, target_item_id),
    CONSTRAINT CK_matching_swipes_direction
        CHECK (direction IN ('LIKE', 'PASS')),
    CONSTRAINT FK_matching_swipes_users
        FOREIGN KEY (swiper_user_id) REFERENCES users (user_id),
    CONSTRAINT FK_matching_swipes_target_items
        FOREIGN KEY (target_item_id) REFERENCES items (item_id),
    CONSTRAINT FK_matching_swipes_offered_items
        FOREIGN KEY (offered_item_id) REFERENCES items (item_id)
);

/* ================================================================
   7. FAVORITES
   Table: favorites
   ================================================================ */
CREATE TABLE IF NOT EXISTS favorites
(
    user_id    BIGINT NOT NULL,
    item_id    BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_favorites
        PRIMARY KEY (user_id, item_id),
    CONSTRAINT FK_favorites_users
        FOREIGN KEY (user_id) REFERENCES users (user_id),
    CONSTRAINT FK_favorites_items
        FOREIGN KEY (item_id) REFERENCES items (item_id)
            ON DELETE CASCADE
);

/* ================================================================
   8. EXCHANGE DEALS
   Table: exchange_deals
   ================================================================ */
CREATE TABLE IF NOT EXISTS exchange_deals
(
    deal_id          BIGSERIAL NOT NULL,
    requester_id     BIGINT NOT NULL,
    receiver_id      BIGINT NOT NULL,
    target_item_id   BIGINT NOT NULL,
    cash_topup       NUMERIC(12,2) NOT NULL
        DEFAULT 0.00,
    topup_direction  VARCHAR(20) NOT NULL
        DEFAULT 'NONE',
    meeting_location VARCHAR(255) NULL,
    meeting_time     TIMESTAMPTZ NULL,
    status           VARCHAR(20) NOT NULL
        DEFAULT 'PENDING',
    note             TEXT NULL,
    cancel_reason    VARCHAR(255) NULL,
    created_at       TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_exchange_deals
        PRIMARY KEY (deal_id),
    CONSTRAINT CK_exchange_deals_participants
        CHECK (requester_id <> receiver_id),
    CONSTRAINT CK_exchange_deals_cash_topup
        CHECK (cash_topup >= 0.00),
    CONSTRAINT CK_exchange_deals_topup_direction
        CHECK (topup_direction IN ('NONE', 'REQUESTER_PAYS', 'RECEIVER_PAYS')),
    CONSTRAINT CK_exchange_deals_status
        CHECK (status IN
            ('PENDING', 'ACCEPTED', 'REJECTED', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT FK_exchange_deals_requester
        FOREIGN KEY (requester_id) REFERENCES users (user_id),
    CONSTRAINT FK_exchange_deals_receiver
        FOREIGN KEY (receiver_id) REFERENCES users (user_id),
    CONSTRAINT FK_exchange_deals_target_items
        FOREIGN KEY (target_item_id) REFERENCES items (item_id)
);

/* ================================================================
   9. EXCHANGE OFFER ITEMS
   Table: exchange_offer_items
   ================================================================ */
CREATE TABLE IF NOT EXISTS exchange_offer_items
(
    deal_id         BIGINT NOT NULL,
    offered_item_id BIGINT NOT NULL,

    CONSTRAINT PK_exchange_offer_items
        PRIMARY KEY (deal_id, offered_item_id),
    CONSTRAINT FK_exchange_offer_items_deals
        FOREIGN KEY (deal_id) REFERENCES exchange_deals (deal_id)
            ON DELETE CASCADE,
    CONSTRAINT FK_exchange_offer_items_items
        FOREIGN KEY (offered_item_id) REFERENCES items (item_id)
);

/* ================================================================
   9A. CONVERSATIONS
   Table: conversations
   ================================================================ */
CREATE TABLE IF NOT EXISTS conversations
(
    conversation_id BIGSERIAL NOT NULL,
    user_low_id     BIGINT NOT NULL,
    user_high_id    BIGINT NOT NULL,
    topic           VARCHAR(200) NULL,
    created_at      TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_conversations
        PRIMARY KEY (conversation_id),
    CONSTRAINT UQ_conversations_participants
        UNIQUE (user_low_id, user_high_id),
    CONSTRAINT CK_conversations_user_order
        CHECK (user_low_id < user_high_id),
    CONSTRAINT FK_conversations_user_low
        FOREIGN KEY (user_low_id) REFERENCES users (user_id),
    CONSTRAINT FK_conversations_user_high
        FOREIGN KEY (user_high_id) REFERENCES users (user_id)
);

/* ================================================================
   9B. MATCH REQUESTS
   Table: match_requests
   ================================================================ */
CREATE TABLE IF NOT EXISTS match_requests
(
    match_id          BIGSERIAL NOT NULL,
    requester_user_id BIGINT NOT NULL,
    offered_item_id   BIGINT NOT NULL,
    requested_item_id BIGINT NOT NULL,
    pair_key          VARCHAR(50) NOT NULL,
    status            VARCHAR(20) NOT NULL
        DEFAULT 'PENDING',
    created_at        TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),
    conversation_id   BIGINT NULL,

    CONSTRAINT PK_match_requests
        PRIMARY KEY (match_id),
    CONSTRAINT UQ_match_requests_pair_key
        UNIQUE (pair_key),
    CONSTRAINT CK_match_requests_status
        CHECK (status IN ('PENDING', 'MATCHED', 'REJECTED')),
    CONSTRAINT FK_match_requests_requester
        FOREIGN KEY (requester_user_id) REFERENCES users (user_id),
    CONSTRAINT FK_match_requests_offered_item
        FOREIGN KEY (offered_item_id) REFERENCES items (item_id),
    CONSTRAINT FK_match_requests_requested_item
        FOREIGN KEY (requested_item_id) REFERENCES items (item_id),
    CONSTRAINT FK_match_requests_conversation
        FOREIGN KEY (conversation_id) REFERENCES conversations (conversation_id)
);

/* ================================================================
   10. REVIEWS
   Table: reviews
   ================================================================ */
CREATE TABLE IF NOT EXISTS reviews
(
    review_id   BIGSERIAL NOT NULL,
    deal_id     BIGINT NOT NULL,
    reviewer_id BIGINT NOT NULL,
    reviewee_id BIGINT NOT NULL,
    rating      SMALLINT NOT NULL,
    comment     TEXT NULL,
    created_at  TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_reviews
        PRIMARY KEY (review_id),
    CONSTRAINT UQ_reviews_deal_reviewer
        UNIQUE (deal_id, reviewer_id),
    CONSTRAINT CK_reviews_rating
        CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT CK_reviews_participants
        CHECK (reviewer_id <> reviewee_id),
    CONSTRAINT FK_reviews_deals
        FOREIGN KEY (deal_id) REFERENCES exchange_deals (deal_id)
            ON DELETE CASCADE,
    CONSTRAINT FK_reviews_reviewer
        FOREIGN KEY (reviewer_id) REFERENCES users (user_id),
    CONSTRAINT FK_reviews_reviewee
        FOREIGN KEY (reviewee_id) REFERENCES users (user_id)
);

/* ================================================================
   11. CHAT MESSAGES
   Table: chat_messages
   ================================================================ */
CREATE TABLE IF NOT EXISTS chat_messages
(
    message_id      BIGSERIAL NOT NULL,
    deal_id         BIGINT NULL,
    conversation_id BIGINT NULL,
    sender_id       BIGINT NOT NULL,
    receiver_id     BIGINT NOT NULL,
    message_type    VARCHAR(20) NOT NULL
        DEFAULT 'TEXT',
    content         TEXT NOT NULL,
    is_read         BOOLEAN NOT NULL
        DEFAULT FALSE,
    sent_at         TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_chat_messages
        PRIMARY KEY (message_id),
    CONSTRAINT CK_chat_messages_type
        CHECK (message_type IN ('TEXT', 'IMAGE', 'SYSTEM')),
    CONSTRAINT CK_chat_messages_participants
        CHECK (sender_id <> receiver_id),
    CONSTRAINT FK_chat_messages_deals
        FOREIGN KEY (deal_id) REFERENCES exchange_deals (deal_id)
            ON DELETE SET NULL,
    CONSTRAINT FK_chat_messages_conversations
        FOREIGN KEY (conversation_id) REFERENCES conversations (conversation_id)
            ON DELETE SET NULL,
    CONSTRAINT FK_chat_messages_sender
        FOREIGN KEY (sender_id) REFERENCES users (user_id),
    CONSTRAINT FK_chat_messages_receiver
        FOREIGN KEY (receiver_id) REFERENCES users (user_id)
);

ALTER TABLE chat_messages
    ADD COLUMN IF NOT EXISTS conversation_id BIGINT NULL;

/* ================================================================
   12. NOTIFICATIONS
   Table: notifications
   ================================================================ */
CREATE TABLE IF NOT EXISTS notifications
(
    notification_id BIGSERIAL NOT NULL,
    user_id         BIGINT NOT NULL,
    title           VARCHAR(150) NOT NULL,
    content         TEXT NOT NULL,
    type            VARCHAR(30) NOT NULL,
    reference_id    BIGINT NULL,
    is_read         BOOLEAN NOT NULL
        DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),

    CONSTRAINT PK_notifications
        PRIMARY KEY (notification_id),
    CONSTRAINT CK_notifications_type
        CHECK (type IN
            ('NEW_OFFER', 'OFFER_ACCEPTED', 'OFFER_REJECTED',
             'DEAL_COMPLETED', 'NEW_MESSAGE', 'SYSTEM',
             'DEAL_REQUEST', 'DEAL_ACCEPTED', 'DEAL_REJECTED')),
    CONSTRAINT FK_notifications_users
        FOREIGN KEY (user_id) REFERENCES users (user_id)
            ON DELETE CASCADE
);

ALTER TABLE notifications
    DROP CONSTRAINT IF EXISTS CK_notifications_type;

ALTER TABLE notifications
    ADD CONSTRAINT CK_notifications_type
    CHECK
    (
        type IN
        (
            'NEW_OFFER', 'OFFER_ACCEPTED', 'OFFER_REJECTED',
            'DEAL_COMPLETED', 'NEW_MESSAGE', 'SYSTEM',
            'DEAL_REQUEST', 'DEAL_ACCEPTED', 'DEAL_REJECTED'
        )
    );

/* ================================================================
   13. REPORTS
   Table: reports
   ================================================================ */
CREATE TABLE IF NOT EXISTS reports
(
    report_id        BIGSERIAL NOT NULL,
    reporter_id      BIGINT NOT NULL,
    reported_item_id BIGINT NULL,
    reported_user_id BIGINT NULL,
    reason           VARCHAR(30) NOT NULL,
    description      TEXT NULL,
    status           VARCHAR(20) NOT NULL
        DEFAULT 'PENDING',
    admin_note       TEXT NULL,
    created_at       TIMESTAMPTZ NOT NULL
        DEFAULT NOW(),
    resolved_at      TIMESTAMPTZ NULL,

    CONSTRAINT PK_reports
        PRIMARY KEY (report_id),
    CONSTRAINT CK_reports_reason
        CHECK (reason IN
            ('FAKE_ITEM', 'SCAM', 'PROHIBITED_GOODS',
             'INAPPROPRIATE_CONTENT', 'OTHER')),
    CONSTRAINT CK_reports_status
        CHECK (status IN ('PENDING', 'RESOLVED', 'DISMISSED')),
    CONSTRAINT CK_reports_target
        CHECK (reported_item_id IS NOT NULL OR reported_user_id IS NOT NULL),
    CONSTRAINT FK_reports_reporter
        FOREIGN KEY (reporter_id) REFERENCES users (user_id),
    CONSTRAINT FK_reports_items
        FOREIGN KEY (reported_item_id) REFERENCES items (item_id),
    CONSTRAINT FK_reports_reported_users
        FOREIGN KEY (reported_user_id) REFERENCES users (user_id)
);

/* ================================================================
   14. INDEXES
   ================================================================ */
DROP INDEX IF EXISTS idx_items_filter;
DROP INDEX IF EXISTS idx_deals_participants;
DROP INDEX IF EXISTS idx_messages_lookup;
DROP INDEX IF EXISTS idx_notifications_user;

CREATE INDEX IF NOT EXISTS IX_items_status_category_city
    ON items (status, category_id, city);

CREATE INDEX IF NOT EXISTS IX_items_user_status_created
    ON items (user_id, status, created_at DESC);

CREATE INDEX IF NOT EXISTS IX_item_images_item_thumbnail_order
    ON item_images (item_id, is_thumbnail DESC, display_order ASC);

CREATE INDEX IF NOT EXISTS IX_matching_swipes_reverse_match
    ON matching_swipes
        (target_item_id, offered_item_id, direction, swiper_user_id);

CREATE INDEX IF NOT EXISTS IX_exchange_deals_participants_status
    ON exchange_deals (requester_id, receiver_id, status);

CREATE INDEX IF NOT EXISTS IX_chat_messages_sender_receiver_sent
    ON chat_messages (sender_id, receiver_id, sent_at, message_id);

CREATE INDEX IF NOT EXISTS IX_chat_messages_receiver_sender_sent
    ON chat_messages (receiver_id, sender_id, sent_at, message_id);

CREATE INDEX IF NOT EXISTS IX_notifications_user_read_created
    ON notifications (user_id, is_read, created_at DESC);

CREATE INDEX IF NOT EXISTS IX_reports_status_created
    ON reports (status, created_at DESC);

/* ================================================================
   15. REVIEW RATING TRIGGER
   Trigger: trg_reviews_update_user_reputation
   ================================================================ */
CREATE OR REPLACE FUNCTION trg_reviews_update_user_reputation_fn()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    WITH changed_reviewees AS
    (
        SELECT DISTINCT inserted_review.reviewee_id
        FROM new_table AS inserted_review
    ),
    review_averages AS
    (
        SELECT
            review.reviewee_id,
            CAST(ROUND(AVG(CAST(review.rating AS NUMERIC(4,2))), 2) AS NUMERIC(3,2))
                AS average_rating
        FROM reviews AS review
        INNER JOIN changed_reviewees AS changed_reviewee
            ON changed_reviewee.reviewee_id = review.reviewee_id
        GROUP BY review.reviewee_id
    )
    UPDATE users AS user_account
    SET reputation_score = review_average.average_rating,
        updated_at = NOW()
    FROM review_averages AS review_average
    WHERE review_average.reviewee_id = user_account.user_id;

    RETURN NULL;
END;
$$;

DROP TRIGGER IF EXISTS trg_reviews_update_user_reputation ON reviews;

CREATE TRIGGER trg_reviews_update_user_reputation
AFTER INSERT ON reviews
REFERENCING NEW TABLE AS new_table
FOR EACH STATEMENT
EXECUTE FUNCTION trg_reviews_update_user_reputation_fn();

/* ================================================================
   16. THỦ TỤC HOÀN TẤT GIAO DỊCH
   Procedure: sp_complete_exchange_deal
   ================================================================ */
CREATE OR REPLACE PROCEDURE sp_complete_exchange_deal
(
    "@deal_id" BIGINT
)
LANGUAGE plpgsql
AS $$
DECLARE
    "@target_item_id" BIGINT;
    "@requester_id" BIGINT;
    "@receiver_id" BIGINT;
    v_row_count INTEGER;
BEGIN
    SELECT
        exchange_deal.target_item_id,
        exchange_deal.requester_id,
        exchange_deal.receiver_id
    INTO
        "@target_item_id",
        "@requester_id",
        "@receiver_id"
    FROM exchange_deals AS exchange_deal
    WHERE exchange_deal.deal_id = "@deal_id"
      AND exchange_deal.status = 'ACCEPTED'
    FOR UPDATE;

    IF "@target_item_id" IS NULL THEN
        RAISE EXCEPTION 'Không tìm thấy giao dịch ACCEPTED cần hoàn tất.'
            USING ERRCODE = 'P0001';
    END IF;

    UPDATE exchange_deals
    SET status = 'COMPLETED',
        updated_at = NOW()
    WHERE deal_id = "@deal_id"
      AND status = 'ACCEPTED';

    GET DIAGNOSTICS v_row_count = ROW_COUNT;

    IF v_row_count <> 1 THEN
        RAISE EXCEPTION 'Trạng thái giao dịch đã thay đổi; không thể hoàn tất.'
            USING ERRCODE = 'P0002';
    END IF;

    UPDATE items
    SET status = 'EXCHANGED',
        updated_at = NOW()
    WHERE item_id = "@target_item_id";

    UPDATE items AS offered_item
    SET status = 'EXCHANGED',
        updated_at = NOW()
    FROM exchange_offer_items AS offer_item
    WHERE offer_item.deal_id = "@deal_id"
      AND offer_item.offered_item_id = offered_item.item_id;

    UPDATE users AS user_account
    SET total_exchanges = user_account.total_exchanges + 1,
        updated_at = NOW()
    WHERE user_account.user_id IN ("@requester_id", "@receiver_id");
END;
$$;

/* ================================================================
   17. VIEW DANH SÁCH VẬT PHẨM ĐANG HOẠT ĐỘNG
   View: vw_active_items_feed
   ================================================================ */
CREATE OR REPLACE VIEW vw_active_items_feed
AS
SELECT
    item.item_id AS item_id,
    item.title AS item_title,
    item.slug AS item_slug,
    item.description AS item_description,
    item.condition_status AS condition_status,
    item.estimated_value AS estimated_value,
    item.exchange_preference AS exchange_preference,
    item.trade_method AS trade_method,
    item.district AS district,
    item.city AS city,
    item.view_count AS view_count,
    item.created_at AS item_created_at,
    category.category_id AS category_id,
    category.category_name AS category_name,
    owner.user_id AS owner_user_id,
    owner.username AS owner_username,
    owner.full_name AS owner_full_name,
    owner.avatar_url AS owner_avatar_url,
    owner.reputation_score AS owner_reputation_score,
    item_thumbnail.image_url AS thumbnail_url,
    (
        SELECT COUNT(*)
        FROM favorites AS favorite
        WHERE favorite.item_id = item.item_id
    ) AS favorite_count
FROM items AS item
INNER JOIN categories AS category
    ON category.category_id = item.category_id
INNER JOIN users AS owner
    ON owner.user_id = item.user_id
LEFT JOIN LATERAL
(
    SELECT
        item_image.image_url
    FROM item_images AS item_image
    WHERE item_image.item_id = item.item_id
    ORDER BY item_image.is_thumbnail DESC,
             item_image.display_order ASC,
             item_image.image_id ASC
    LIMIT 1
) AS item_thumbnail ON TRUE
WHERE item.status = 'AVAILABLE'
  AND category.is_active = TRUE
  AND owner.is_active = TRUE;

/* ================================================================
   18. DỮ LIỆU DANH MỤC BẮT BUỘC
   ================================================================ */
UPDATE roles AS existing_role
SET description = role_seed.description
FROM
(
    VALUES
        ('ROLE_ADMIN', 'Quản trị viên hệ thống'),
        ('ROLE_MODERATOR', 'Kiểm duyệt nội dung'),
        ('ROLE_USER', 'Người dùng thông thường')
) AS role_seed (role_name, description)
WHERE role_seed.role_name = existing_role.role_name;

INSERT INTO roles (role_name, description)
SELECT role_seed.role_name, role_seed.description
FROM
(
    VALUES
        ('ROLE_ADMIN', 'Quản trị viên hệ thống'),
        ('ROLE_MODERATOR', 'Kiểm duyệt nội dung'),
        ('ROLE_USER', 'Người dùng thông thường')
) AS role_seed (role_name, description)
WHERE NOT EXISTS
(
    SELECT 1
    FROM roles AS existing_role
    WHERE existing_role.role_name = role_seed.role_name
);

UPDATE categories AS existing_category
SET category_name = category_seed.category_name,
    is_active = TRUE
FROM
(
    VALUES
        ('Sách & học tập', 'sach-hoc-tap'),
        ('Thời trang & phụ kiện', 'thoi-trang-phu-kien'),
        ('Đồ điện tử', 'do-dien-tu'),
        ('Thể thao & giải trí', 'the-thao-giai-tri'),
        ('Đồ gia dụng & nội thất', 'do-gia-dung-noi-that')
) AS category_seed (category_name, slug)
WHERE category_seed.slug = existing_category.slug;

INSERT INTO categories (category_name, slug)
SELECT category_seed.category_name, category_seed.slug
FROM
(
    VALUES
        ('Sách & học tập', 'sach-hoc-tap'),
        ('Thời trang & phụ kiện', 'thoi-trang-phu-kien'),
        ('Đồ điện tử', 'do-dien-tu'),
        ('Thể thao & giải trí', 'the-thao-giai-tri'),
        ('Đồ gia dụng & nội thất', 'do-gia-dung-noi-that')
) AS category_seed (category_name, slug)
WHERE NOT EXISTS
(
    SELECT 1
    FROM categories AS existing_category
    WHERE existing_category.slug = category_seed.slug
);
```[cite: 4]

### Lưu ý khi gọi procedure hoặc truy vấn trên PostgreSQL
* Các tham số/biến trong `sp_complete_exchange_deal` được giữ nguyên tên `"@deal_id"`, `"@target_item_id"`, `"@requester_id"`, `"@receiver_id"` bằng dấu ngoặc kép (vì PostgreSQL không cho biến PL/pgSQL bắt đầu bằng `@` nếu không đặt trong dấu ngoặc kép). Khi gọi thủ tục bằng tay trong PostgreSQL, dùng cú pháp: `CALL sp_complete_exchange_deal(1);` (thay vì `EXEC` như ở SQL Server)[cite: 4].
* Các cột kiểu `BOOLEAN` (`is_active`, `is_verified`, `is_read`, `is_thumbnail`, `used`) dùng `TRUE` / `FALSE` thay cho `1` / `0` như trong T-SQL[cite: 4].