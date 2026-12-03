package by.bsuir.platform.catalog;

import by.bsuir.platform.contracts.Api;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
public class CatalogService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogService.class);
    private static final TypeReference<List<Api.RoomCard>> ROOMS = new TypeReference<>() {
    };
    private final CatalogRepository repository;
    private final ObjectProvider<StringRedisTemplate> cache;
    private final ObjectMapper json;
    private final String cachePrefix;

    public CatalogService(CatalogRepository repository,
                          ObjectProvider<StringRedisTemplate> cache,
                          ObjectMapper json,
                          @Value("${cache.key.prefix:}") String cachePrefix) {
        this.repository = repository;
        this.cache = cache;
        this.json = json;
        this.cachePrefix = cachePrefix;
    }

    public Optional<Api.HotelView> hotel(long hotelId) {
        return repository.hotel(hotelId);
    }

    public List<Api.RoomCard> search(String city, LocalDate checkIn, LocalDate checkOut, int guests, Double minStars) {
        String key = "catalog:search:" + cachePrefix + ":" + city + "|" + checkIn + "|" + checkOut + "|" + guests + "|" + minStars;
        StringRedisTemplate redis = cache.getIfAvailable();
        if (redis != null) {
            try {
                String cached = redis.opsForValue().get(key);
                if (cached != null) {
                    log.info("Catalog поиск из кэша {}", key);
                    return json.readValue(cached, ROOMS);
                }
            } catch (Exception ex) {
                log.warn("Кэш каталога недоступен: {}", ex.toString());
            }
        }
        List<Api.RoomCard> rows = repository.search(city, checkIn, checkOut, guests, minStars);
        if (redis != null) {
            try {
                redis.opsForValue().set(key, json.writeValueAsString(rows), Duration.ofSeconds(10));
            } catch (Exception ex) {
                log.warn("Кэш каталога не записан: {}", ex.toString());
            }
        }
        log.info("Catalog поиск {} {}-{}", city, checkIn, checkOut);
        return rows;
    }

    public Optional<Api.RoomCard> getRoom(long roomId, LocalDate checkIn, LocalDate checkOut) {
        return repository.getRoom(roomId, checkIn, checkOut);
    }

    public boolean isFree(long roomId, LocalDate checkIn, LocalDate checkOut) {
        return repository.isFree(roomId, checkIn, checkOut);
    }

    public int activeRooms(long hotelId) {
        return repository.activeRooms(hotelId);
    }

    public void hold(long roomId, LocalDate checkIn, LocalDate checkOut, long bookingId) {
        repository.hold(roomId, checkIn, checkOut, bookingId);
    }

    public void release(long bookingId) {
        repository.release(bookingId);
    }

    public void confirmSold(long bookingId) {
        repository.confirmSold(bookingId);
    }

    public int heldNights(long bookingId) {
        return repository.heldNights(bookingId);
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("Catalog: своя схема catalog, отелей {}", repository.countHotels());
    }
}
