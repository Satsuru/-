package by.bsuir.platform.booking;

import by.bsuir.platform.contracts.Api;
import by.bsuir.platform.contracts.BusEvent;
import by.bsuir.platform.contracts.Dates;
import by.bsuir.platform.contracts.Failures;
import by.bsuir.platform.contracts.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Сценарий брони: каталог, цена и оплата вызываются по gRPC.
 * Уведомление и аналитика получают событие через Kafka.
 */
@Service
public class BookingFlow {

    private static final Logger log = LoggerFactory.getLogger(BookingFlow.class);
    private final BookingService bookings;
    private final BookingRemotes remotes;
    private final BookingOutbox outbox;

    public BookingFlow(BookingService bookings, BookingRemotes remotes, BookingOutbox outbox) {
        this.bookings = bookings;
        this.remotes = remotes;
        this.outbox = outbox;
    }

    public Api.BookingView create(long userId, long roomId, LocalDate checkIn, LocalDate checkOut, int guests) {
        sweep();
        Dates.requireStay(checkIn, checkOut, guests);
        log.info("Создание брони, номер {}, гость {}", roomId, userId);
        Api.RoomCard room = remotes.room(roomId, checkIn, checkOut)
                .orElseThrow(() -> new Failures.NotFoundException("Номер не найден"));
        if (guests > room.capacity()) {
            throw new Failures.BadRequestException("В номере недостаточно мест");
        }
        Api.PriceQuote price = remotes.price(room.hotelId(), room.basePrice(), room.occupancyRatio(), checkIn, checkOut, guests);
        Api.BookingView created = bookings.create(userId, room.roomId(), room.hotelId(), checkIn, checkOut, guests, room.basePrice(), price);
        try {
            remotes.hold(room.roomId(), checkIn, checkOut, created.id());
        } catch (RuntimeException ex) {
            releaseQuietly(created.id());
            bookings.abort(created.id());
            log.warn("Удержание номера для брони {} не выполнено: {}", created.id(), ex.toString());
            throw ex;
        }
        send(Topics.BOOKING_CREATED, BusEvent.of(
                BusEvent.BOOKING_CREATED, created.id(), userId, room.hotelId(), price.total().toPlainString(),
                checkIn.toString(), checkOut.toString(), null, null
        ));
        return created;
    }

    public Api.BookingView pay(long userId, long bookingId, String method) {
        log.info("Оплата брони {} пользователем {}", bookingId, userId);
        try {
            bookings.preparePay(userId, bookingId);
        } catch (Failures.HoldExpiredException ex) {
            remotes.release(ex.bookingId());
            bookings.markCancelled(ex.bookingId());
            log.info("Срок удержания брони {} истёк, бронь отменена", bookingId);
            throw ex;
        }
        Api.BookingView current = bookings.get(bookingId, userId);
        if (current == null) {
            throw new Failures.NotFoundException("Бронь не найдена");
        }
        int rooms = remotes.activeRooms(current.hotelId());
        String status = remotes.pay(current.id(), userId, BigDecimal.valueOf(current.totalPrice()), method,
                current.hotelId(), current.checkIn(), current.checkOut(), rooms);
        if (!"COMPLETED".equals(status)) {
            log.info("Оплата брони {} не прошла", bookingId);
            throw new Failures.BadRequestException("Оплата не прошла");
        }
        remotes.confirmSold(current.id());
        Api.BookingView paid = bookings.markPaid(userId, bookingId);
        log.info("Бронь {} оплачена", bookingId);
        return paid;
    }

    public Api.BookingView cancel(long actorId, boolean staff, long bookingId) {
        Api.BookingView row = bookings.prepareCancel(actorId, staff, bookingId);
        remotes.release(row.id());
        Api.BookingView cancelled = bookings.markCancelled(row.id());
        long owner = bookings.owner(row.id());
        send(Topics.BOOKING_CANCELLED, BusEvent.of(
                BusEvent.BOOKING_CANCELLED, cancelled.id(), owner, cancelled.hotelId(),
                BigDecimal.valueOf(cancelled.totalPrice()).toPlainString(),
                cancelled.checkIn(), cancelled.checkOut(), null, null
        ));
        log.info("Бронь {} отменена, уведомление владельцу {}", bookingId, owner);
        return cancelled;
    }

    public void sweep() {
        for (Long id : bookings.overdue()) {
            try {
                Api.BookingView row = bookings.view(id);
                remotes.release(id);
                bookings.markCancelled(id);
                send(Topics.BOOKING_CANCELLED, BusEvent.of(
                        BusEvent.BOOKING_CANCELLED, id, bookings.owner(id), row.hotelId(),
                        BigDecimal.valueOf(row.totalPrice()).toPlainString(),
                        row.checkIn(), row.checkOut(), null, null
                ));
                log.info("Просроченная бронь {} отменена", id);
            } catch (RuntimeException ex) {
                log.warn("Не удалось закрыть просроченную бронь {}: {}", id, ex.toString());
            }
        }
    }

    private void releaseQuietly(long bookingId) {
        try {
            remotes.release(bookingId);
        } catch (RuntimeException ex) {
            log.warn("Не удалось снять удержание брони {}: {}", bookingId, ex.toString());
        }
    }

    private void send(String topic, BusEvent event) {
        outbox.enqueue(topic, event);
        outbox.flush();
    }
}
