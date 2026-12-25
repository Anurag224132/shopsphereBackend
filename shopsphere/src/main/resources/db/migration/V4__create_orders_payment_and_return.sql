CREATE TABLE orders
(
    order_id      UUID PRIMARY KEY        DEFAULT gen_random_uuid(),
    user_id       UUID           NOT NULL,
    status        VARCHAR(20)    NOT NULL DEFAULT 'CREATED',
    currency      VARCHAR(3)     NOT NULL DEFAULT 'INR',
    total_amount  NUMERIC(12, 2) NOT NULL CHECK (total_amount >= 0),
    address_line  VARCHAR(255)   NOT NULL,
    mobile_number VARCHAR(20)    NOT NULL,
    name          VARCHAR(255)   NOT NULL,
    landmark      VARCHAR(255),
    city          VARCHAR(255),
    state         VARCHAR(255),
    country       VARCHAR(255),
    pincode       VARCHAR(20)    NOT NULL,
    address_type  VARCHAR(20),
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT fk_orders_user
        FOREIGN KEY (user_id) REFERENCES users (user_id),
    CONSTRAINT chk_orders_address_type
        CHECK (address_type IN ('HOME', 'OFFICE', 'OTHER')),
    CONSTRAINT chk_orders_status
        CHECK (status IN (
                          'CREATED', 'PAYMENT_PENDING', 'CONFIRMED',
                          'SHIPPED', 'DELIVERED', 'CANCELLED'
            ))
);

CREATE TABLE order_item
(
    order_item_id UUID PRIMARY KEY        DEFAULT gen_random_uuid(),
    order_id      UUID           NOT NULL,
    product_id    UUID           NOT NULL,
    product_name  VARCHAR(255)   NOT NULL,
    product_sku   VARCHAR(100)   NOT NULL,
    quantity      INTEGER        NOT NULL CHECK (quantity > 0),
    unit_price    NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0),
    total_amount  NUMERIC(12, 2) NOT NULL CHECK (total_amount >= 0),
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT fk_order_item_order
        FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE CASCADE,
    CONSTRAINT fk_order_item_product
        FOREIGN KEY (product_id) REFERENCES products (product_id)
);

CREATE TABLE payment
(
    payment_id            UUID PRIMARY KEY        DEFAULT gen_random_uuid(),
    order_id              UUID           NOT NULL,
    amount                NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    currency              VARCHAR(3)     NOT NULL DEFAULT 'INR',
    transaction_reference VARCHAR(255),
    attempt_number        INTEGER        NOT NULL CHECK (attempt_number > 0),
    idempotency_key       VARCHAR(255)   NOT NULL,
    payment_method        VARCHAR(30)    NOT NULL,
    status                VARCHAR(30)    NOT NULL DEFAULT 'INITIATED',
    created_at            TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT uk_payment_order_attempt
        UNIQUE (order_id, attempt_number),
    CONSTRAINT uk_payment_idempotency_key
        UNIQUE (idempotency_key),
    CONSTRAINT fk_payment_order
        FOREIGN KEY (order_id) REFERENCES orders (order_id),
    CONSTRAINT chk_payment_method
        CHECK (payment_method IN ('CARD', 'UPI', 'NET_BANKING', 'WALLET')),
    CONSTRAINT chk_payment_status
        CHECK (status IN (
                          'INITIATED', 'PROCESSING', 'SUCCESS',
                          'FAILED', 'TIMEOUT', 'CANCELLED'
            ))
);


CREATE TABLE return_request
(
    return_request_id UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    order_id          UUID        NOT NULL,
    order_item_id     UUID        NOT NULL,
    reason            TEXT        NOT NULL,
    status            VARCHAR(30) NOT NULL DEFAULT 'REQUESTED',
    refund_status     VARCHAR(30) NOT NULL DEFAULT 'NONE',
    requested_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at      TIMESTAMPTZ,

    CONSTRAINT fk_return_request_order
        FOREIGN KEY (order_id) REFERENCES orders (order_id),
    CONSTRAINT fk_return_request_order_item
        FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id),
    CONSTRAINT chk_return_request_status
        CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'UNDER_INSPECTION')),
    CONSTRAINT chk_return_request_refund_status
        CHECK (refund_status IN ('NONE', 'INITIATED', 'COMPLETED', 'FAILED'))
);
