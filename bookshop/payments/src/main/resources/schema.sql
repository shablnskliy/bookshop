CREATE TABLE payments (id UUID PRIMARY KEY, order_id UUID UNIQUE NOT NULL,
 amount_minor BIGINT, status VARCHAR, version INT DEFAULT 0);
