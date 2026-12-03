package by.bsuir.platform.contracts;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Клиентские контракты шлюза. Их реализуют gRPC-адаптеры.
 * Классы сервисов с базой эти интерфейсы не реализуют.
 */
public final class Clients {

    private Clients() {
    }

    public interface IdentityClient {
        Api.UserView me(long userId);

        Api.AuthPayload register(String email, String password, String fullName, String phone);

        Api.AuthPayload login(String email, String password);

        Api.UserView userByToken(String token);

        void logout(String token);
    }

    public interface CatalogClient {
        Optional<Api.HotelView> hotel(long hotelId);

        List<Api.RoomCard> search(String city, LocalDate checkIn, LocalDate checkOut, int guests, Double minStars);

        Optional<Api.RoomCard> getRoom(long roomId, LocalDate checkIn, LocalDate checkOut);

        boolean isFree(long roomId, LocalDate checkIn, LocalDate checkOut);

        int activeRooms(long hotelId);

        void hold(long roomId, LocalDate checkIn, LocalDate checkOut, long bookingId);

        void release(long bookingId);

        void confirmSold(long bookingId);
    }

    public interface PricingClient {
        Api.PriceQuote calculate(
                long hotelId,
                BigDecimal basePrice,
                BigDecimal occupancyRatio,
                LocalDate checkIn,
                LocalDate checkOut,
                int guests
        );

        void recordView(long hotelId, LocalDate viewDate);
    }

    public interface BookingClient {
        List<Api.BookingView> listMine(long userId, String status, Api.BookingSort sort);

        Optional<Api.BookingView> get(long bookingId, long userId);

        Api.BookingStats stats(long userId);

        Api.BookingView create(long userId, long roomId, LocalDate checkIn, LocalDate checkOut, int guests);

        Api.BookingView pay(long userId, long bookingId, String method);

        Api.BookingView cancel(long actorId, boolean staff, long bookingId);

        void sweep();
    }

    public interface NotificationClient {
        List<Api.NotificationView> listMine(long userId);
    }

    public interface AssistantClient {
        Api.DialogView ask(long userId, Long dialogId, String guestText, String answer, boolean escalated);
    }

    public interface AnalyticsClient {
        Api.OccupancyRevenueView occupancyAndRevenue(long hotelId, LocalDate from, LocalDate to);
    }
}
