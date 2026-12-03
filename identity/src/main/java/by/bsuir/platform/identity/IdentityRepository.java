package by.bsuir.platform.identity;

import by.bsuir.platform.contracts.Api;
import by.bsuir.platform.contracts.Failures;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// Работа с базой Identity: пользователи, хеши паролей и роли.
@Repository
class IdentityRepository {

    private final JdbcTemplate jdbc;

    IdentityRepository(@Qualifier("identityJdbc") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Credential(long id, String hash) {
    }

    Api.UserView find(long userId) {
        List<Api.UserView> rows = jdbc.query(
                "select id, email, full_name, phone from identity.users where id = ? and active = true",
                (rs, n) -> new Api.UserView(rs.getLong("id"), rs.getString("email"), rs.getString("full_name"), rs.getString("phone"), List.of()),
                userId
        );
        if (rows.isEmpty()) {
            throw new Failures.NotFoundException("Пользователь не найден");
        }
        // Роль читается из своей таблицы, не из тела запроса клиента.
        List<String> roles = jdbc.query(
                "select role_code from identity.user_roles where user_id = ? order by id",
                (rs, n) -> rs.getString("role_code"),
                userId
        );
        Api.UserView user = rows.get(0);
        return new Api.UserView(user.id(), user.email(), user.fullName(), user.phone(), roles);
    }

    Credential credential(String email) {
        List<Credential> rows = jdbc.query(
                "select id, password_hash from identity.users where lower(email) = lower(?) and active = true",
                (rs, n) -> new Credential(rs.getLong("id"), rs.getString("password_hash")),
                email
        );
        return rows.isEmpty() ? null : rows.get(0);
    }

    void hashPlainPasswords(java.util.function.Function<String, String> encode) {
        List<Credential> rows = jdbc.query(
                "select id, password_hash from identity.users",
                (rs, n) -> new Credential(rs.getLong("id"), rs.getString("password_hash"))
        );
        for (Credential row : rows) {
            if (row.hash() != null && !row.hash().startsWith("$2")) {
                jdbc.update("update identity.users set password_hash = ? where id = ?", encode.apply(row.hash()), row.id());
            }
        }
    }

    boolean emailTaken(String email) {
        Integer count = jdbc.queryForObject(
                "select count(*) from identity.users where lower(email) = lower(?)",
                Integer.class,
                email
        );
        return count != null && count > 0;
    }

    @Transactional
    public long insertUser(String email, String password, String fullName, String phone) {
        long id = nextId("user");
        jdbc.update("insert into identity.users (id, email, password_hash, full_name, phone, active) values (?, ?, ?, ?, ?, true)",
                id, email, password, fullName, phone);
        // Новый пользователь всегда гость. Роль сотрудника и администратора регистрация не выдаёт.
        jdbc.update("insert into identity.user_roles (id, user_id, role_code) values (?, ?, 'GUEST')", nextId("role"), id);
        return id;
    }

    List<Long> staffIds() {
        return jdbc.query(
                "select user_id from identity.user_roles where role_code = 'WORKER' order by user_id",
                (rs, n) -> rs.getLong("user_id")
        );
    }

    void seedIfEmpty() {
        if (countUsers() > 0) {
            return;
        }
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.addScript(new ClassPathResource("db/identity-data.sql"));
        populator.execute(jdbc.getDataSource());
    }

    private long nextId(String name) {
        int updated = jdbc.update("update identity.id_seq set next_id = next_id + 1 where name = ?", name);
        if (updated == 0) {
            throw new IllegalStateException("Нет счётчика " + name);
        }
        Long id = jdbc.queryForObject("select next_id - 1 from identity.id_seq where name = ?", Long.class, name);
        return id == null ? 1 : id;
    }

    int countUsers() {
        Integer count = jdbc.queryForObject("select count(*) from identity.users", Integer.class);
        return count == null ? 0 : count;
    }
}
