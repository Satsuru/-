CREATE SCHEMA IF NOT EXISTS payment;

CREATE TABLE payment.payments (
    id BIGINT PRIMARY KEY,
    booking_id BIGINT NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    amount DECIMAL(12, 2) NOT NULL,
    method VARCHAR(40) NOT NULL,
    status VARCHAR(20) NOT NULL,
    provider_ref VARCHAR(80),
    event_id VARCHAR(64)
);

CREATE TABLE payment.outbox (
    id BIGINT PRIMARY KEY,
    event_id VARCHAR(64) NOT NULL UNIQUE,
    topic VARCHAR(80) NOT NULL,
    payload VARCHAR(4000) NOT NULL,
    sent BOOLEAN NOT NULL
);
