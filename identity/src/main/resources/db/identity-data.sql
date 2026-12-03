-- Пароли здесь учебные. При старте IdentityService заменяет их хешем BCrypt.
-- guest@hotel.local / guest, worker@hotel.local / worker, admin@hotel.local / admin.
INSERT INTO identity.users (id, email, password_hash, full_name, phone, active) VALUES
    (1, 'guest@hotel.local', 'guest', 'Анна Гость', '+375291112233', TRUE),
    (2, 'worker@hotel.local', 'worker', 'Иван Сотрудник', NULL, TRUE),
    (3, 'admin@hotel.local', 'admin', 'Мария Администратор', NULL, TRUE);

INSERT INTO identity.user_roles (id, user_id, role_code) VALUES
    (1, 1, 'GUEST'),
    (2, 2, 'WORKER'),
    (3, 3, 'ADMIN');

INSERT INTO identity.id_seq (name, next_id) VALUES
    ('user', 4),
    ('role', 4);
