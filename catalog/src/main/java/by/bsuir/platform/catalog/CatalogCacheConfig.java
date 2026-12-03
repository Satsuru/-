package by.bsuir.platform.catalog;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Кэш поиска включается отдельно: без Redis каталог продолжает читать свою базу. */
@Configuration
@ConditionalOnProperty(name = "cache.redis.enabled", havingValue = "true")
class CatalogCacheConfig {

    @Bean
    StringRedisTemplate catalogRedis() {
        RedisStandaloneConfiguration configuration = new RedisStandaloneConfiguration("127.0.0.1", 6379);
        LettuceConnectionFactory factory = new LettuceConnectionFactory(configuration);
        factory.afterPropertiesSet();
        return new StringRedisTemplate(factory);
    }
}
