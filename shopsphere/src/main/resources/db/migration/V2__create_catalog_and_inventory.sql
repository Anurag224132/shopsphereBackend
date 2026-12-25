CREATE TABLE category
(
    category_id UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    name        VARCHAR(255) NOT NULL,
    description TEXT,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT chk_category_status
        CHECK ( status IN ('ACTIVE', 'INACTIVE', 'DISCONTINUED'))
);

CREATE TABLE products
(
    product_id  UUID PRIMARY KEY        DEFAULT gen_random_uuid(),
    name        VARCHAR(255)   NOT NULL,
    description TEXT,
    price       NUMERIC(12, 2) NOT NULL CHECK (price >= 0),
    sku         VARCHAR(100)   NOT NULL,
    status      VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT uk_products_sku UNIQUE (sku),
    CONSTRAINT chk_products_status
        CHECK (status IN ('ACTIVE', 'INACTIVE', 'DISCONTINUED'))

);

CREATE TABLE product_category
(
    product_id  UUID NOT NULL,
    category_id UUID NOT NULL,

    PRIMARY KEY (product_id, category_id),
    CONSTRAINT fk_product_category_product
        FOREIGN KEY (product_id) REFERENCES products (product_id) ON DELETE CASCADE,
    CONSTRAINT fk_product_category_category
        FOREIGN KEY (category_id) REFERENCES category (category_id) ON DELETE CASCADE
);


CREATE TABLE inventory
(
    inventory_id       UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    product_id         UUID        NOT NULL,
    quantity_available INTEGER     NOT NULL DEFAULT 0 CHECK (quantity_available >= 0),
    quantity_reserved  INTEGER     NOT NULL DEFAULT 0 CHECK (quantity_reserved >= 0),
    quantity_sold      INTEGER     NOT NULL DEFAULT 0 CHECK (quantity_sold >= 0),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT fk_inventory_product
        FOREIGN KEY (product_id) REFERENCES products (product_id),
    CONSTRAINT uk_inventory_product
        UNIQUE (product_id)

);


