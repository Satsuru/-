package by.bsuir.platform.identity;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Активные сессии. Ключ живёт 2 часа, после этого Redis удаляет его сам. */
@Component
public class Sessions {

    private static final Duration TTL = Duration.ofHours(2);
    private final StringRedisTemplate redis;

    public Sessions(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void save(String jti, long userId) {
        redis.opsForValue().set(key(jti), Long.toString(userId), TTL);
    }

    public boolean active(String jti, long userId) {
        String stored = redis.opsForValue().get(key(jti));
        return stored != null && stored.equals(Long.toString(userId));
    }

    public void delete(String jti) {
        redis.delete(key(jti));
    }

    private String key(String jti) {
        return "session:" + jti;
    }
}
