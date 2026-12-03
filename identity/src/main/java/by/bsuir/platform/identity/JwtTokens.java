package by.bsuir.platform.identity;

import by.bsuir.platform.contracts.Failures;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/** Подпись и проверка JWT. Срок токена — 2 часа. Сессию этот класс не хранит. */
@Component
public class JwtTokens {

    private final SecretKey key;

    public JwtTokens(@Value("${auth.jwt.secret}") String secret) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Задайте JWT_SECRET длиной не меньше 32 байт");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String issue(long userId, String jti) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(Long.toString(userId))
                .id(jti)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofHours(2))))
                .signWith(key)
                .compact();
    }

    public Jws<Claims> parse(String token) {
        try {
            return Jwts.parser().verifyWith(key).build().parseSignedClaims(token);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new Failures.UnauthorizedException("Нужна авторизация");
        }
    }
}
