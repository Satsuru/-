package by.bsuir.platform.identity;

import by.bsuir.platform.contracts.Api;
import by.bsuir.platform.contracts.Failures;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.DependsOn;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

// Основная логика авторизации: регистрация, вход, JWT и проверка сессии Redis.
@Service
@DependsOn("identitySchema")
public class IdentityService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(IdentityService.class);
    private final IdentityRepository repository;
    private final PasswordEncoder passwords;
    private final JwtTokens tokens;
    private final Sessions sessions;

    public IdentityService(IdentityRepository repository, PasswordEncoder passwords, JwtTokens tokens, Sessions sessions) {
        this.repository = repository;
        this.passwords = passwords;
        this.tokens = tokens;
        this.sessions = sessions;
    }

    public List<Long> staff() {
        return repository.staffIds();
    }

    public Api.UserView me(long userId) {
        return repository.find(userId);
    }

    /** Регистрация: проверка почты и пароля, запись пользователя с ролью GUEST, выдача JWT. */
    public Api.AuthPayload register(String email, String password, String fullName, String phone) {
        if (email == null || !email.contains("@")) {
            throw new Failures.BadRequestException("Укажите почту");
        }
        if (password == null || password.length() < 4) {
            throw new Failures.BadRequestException("Пароль короче 4 символов");
        }
        if (fullName == null || fullName.isBlank()) {
            throw new Failures.BadRequestException("Укажите имя");
        }
        if (repository.emailTaken(email)) {
            throw new Failures.BadRequestException("Такая почта уже зарегистрирована");
        }
        long id = repository.insertUser(email.trim(), passwords.encode(password), fullName.trim(), phone);
        return issue(id);
    }

    /** Вход: пароль сравнивается с хешем, при успехе создаются JWT и сессия в Redis. */
    public Api.AuthPayload login(String email, String password) {
        IdentityRepository.Credential row = repository.credential(email);
        if (row == null || password == null || !passwords.matches(password, row.hash())) {
            throw new Failures.UnauthorizedException("Неверная почта или пароль");
        }
        return issue(row.id());
    }

    /** Защищённый запрос: подпись JWT и совпадение subject с пользователем, записанным в Redis. */
    public Api.UserView verify(String token) {
        var claims = tokens.parse(token).getPayload();
        long userId;
        try {
            userId = Long.parseLong(claims.getSubject());
        } catch (NumberFormatException ex) {
            throw new Failures.UnauthorizedException("Нужна авторизация");
        }
        if (!sessions.active(claims.getId(), userId)) {
            throw new Failures.UnauthorizedException("Сессия не активна");
        }
        return repository.find(userId);
    }

    /** Выход удаляет сессию. Тот же JWT после этого больше не проходит verify. */
    public void logout(String token) {
        sessions.delete(tokens.parse(token).getPayload().getId());
    }

    /** Общий шаг входа и регистрации: сессия в Redis, затем подписанный JWT с её идентификатором. */
    private Api.AuthPayload issue(long userId) {
        String jti = UUID.randomUUID().toString();
        sessions.save(jti, userId);
        return new Api.AuthPayload(tokens.issue(userId, jti), repository.find(userId));
    }

    @Override
    public void run(ApplicationArguments args) {
        repository.seedIfEmpty();
        repository.hashPlainPasswords(passwords::encode);
        log.info("Identity: своя схема identity, пользователей {}", repository.countUsers());
    }
}
