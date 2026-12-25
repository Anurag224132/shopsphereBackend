CREATE TABLE users
(
    user_id                   UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    name                      VARCHAR(255) NOT NULL,
    email                     VARCHAR(255) NOT NULL,
    password_hash             VARCHAR(255) NOT NULL,
    mobile_number             VARCHAR(20)  NOT NULL,
    email_verified            BOOLEAN      NOT NULL DEFAULT FALSE,
    profile_picture_url       TEXT,
    profile_picture_public_id VARCHAR(255),
    role                      VARCHAR(30)  NOT NULL,
    status                    VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT chk_users_role CHECK (role IN ('CUSTOMER', 'ADMIN', 'INVENTORY_MANAGER')),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'BLOCKED', 'INACTIVE'))
);

CREATE TABLE email_verification_tokens
(
    email_verification_token_id UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    user_id                     UUID        NOT NULL,
    token_hash                  TEXT        NOT NULL,
    expires_at                  TIMESTAMPTZ NOT NULL,
    used_at                     TIMESTAMPTZ,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uk_email_verification_tokens_token_hash
        UNIQUE (token_hash),
    CONSTRAINT fk_email_verification_tokens_user
        FOREIGN KEY (user_id) REFERENCES users (user_id)
);

CREATE TABLE address
(
    address_id    UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    user_id       UUID         NOT NULL,
    address_line  VARCHAR(255) NOT NULL,
    mobile_number VARCHAR(20),
    name          VARCHAR(255),
    landmark      VARCHAR(255),
    city          VARCHAR(255) NOT NULL,
    state         VARCHAR(255) NOT NULL,
    country       VARCHAR(255) NOT NULL,
    pincode       VARCHAR(20)  NOT NULL,
    address_type  VARCHAR(20)  NOT NULL,
    is_default    BOOLEAN               DEFAULT FALSE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT fk_address_user
        FOREIGN KEY (user_id) REFERENCES users (user_id),
    CONSTRAINT chk_address_type
        CHECK (address_type IN ('HOME', 'OFFICE', 'OTHER'))
);


CREATE TABLE notification
(
    notification_id UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL,
    type            VARCHAR(50)  NOT NULL,
    status          VARCHAR(50)  NOT NULL DEFAULT 'PENDING',
    channel         VARCHAR(50)  NOT NULL,
    title           VARCHAR(255) NOT NULL,
    message         TEXT         NOT NULL,
    reference_type  VARCHAR(100),
    reference_id    VARCHAR(255),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT fk_notification_user
        FOREIGN KEY (user_id) REFERENCES users (user_id),
    CONSTRAINT chk_notification_type
        CHECK (type IN (
                        'ORDER_CONFIRMED', 'ORDER_CANCELLED', 'PAYMENT_SUCCESS',
                        'PAYMENT_FAILED', 'ORDER_SHIPPED', 'ORDER_DELIVERED',
                        'REFUND_INITIATED'
            )),
    CONSTRAINT chk_notification_status
        CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT chk_notification_channel
        CHECK (channel IN ('EMAIL', 'SMS', 'PUSH', 'IN_APP'))
);

CREATE TABLE audit_log
(
    audit_log_id UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    user_id      UUID,
    action       VARCHAR(255) NOT NULL,
    entity_type  VARCHAR(100) NOT NULL,
    entity_id    UUID         NOT NULL,
    description  TEXT,
    ip_address   VARCHAR(45),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT fk_audit_log_user
        FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE SET NULL,
    CONSTRAINT chk_audit_log_entity_type
        CHECK (entity_type IN (
                               'USER', 'ADDRESS', 'PRODUCT', 'CATEGORY', 'INVENTORY',
                               'INVENTORY_MOVEMENT', 'CART', 'CART_ITEM', 'ORDER', 'ORDER_ITEM',
                               'PAYMENT', 'REFUND', 'RETURN_REQUEST', 'NOTIFICATION',
                               'AUDIT_LOG', 'EMAIL_VERIFICATION_TOKEN', 'USER_SESSION'
            ))
);


CREATE TABLE user_session
(
    session_id         UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    user_id            UUID        NOT NULL,
    refresh_token_hash TEXT        NOT NULL,
    device_info        VARCHAR(255),
    ip_address         VARCHAR(45),
    expires_at         TIMESTAMPTZ NOT NULL,
    revoked_at         TIMESTAMPTZ,
    replaced_by        UUID,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uk_user_session_refresh_token_hash
        UNIQUE (refresh_token_hash),
    CONSTRAINT fk_user_session_user
        FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_user_session_replaced_by
        FOREIGN KEY (replaced_by) REFERENCES user_session (session_id) ON DELETE SET NULL
);

