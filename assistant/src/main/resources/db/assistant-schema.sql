CREATE SCHEMA IF NOT EXISTS assistant;

CREATE TABLE assistant.dialogs (
    id BIGINT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL
);

CREATE TABLE assistant.messages (
    id BIGINT PRIMARY KEY,
    dialog_id BIGINT NOT NULL,
    author VARCHAR(20) NOT NULL,
    body VARCHAR(1000) NOT NULL
);

CREATE TABLE assistant.outbox (
    id BIGINT PRIMARY KEY,
    event_id VARCHAR(64) NOT NULL UNIQUE,
    topic VARCHAR(80) NOT NULL,
    payload VARCHAR(4000) NOT NULL,
    sent BOOLEAN NOT NULL
);
