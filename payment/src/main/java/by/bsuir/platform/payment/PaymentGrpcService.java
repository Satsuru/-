package by.bsuir.platform.payment;

import by.bsuir.platform.contracts.Rpc;
import by.bsuir.platform.contracts.grpc.PaymentApiGrpc;
import by.bsuir.platform.contracts.grpc.PaymentRequest;
import by.bsuir.platform.contracts.grpc.PaymentResult;
import io.grpc.stub.StreamObserver;

import java.math.BigDecimal;

/** gRPC-сервер оплаты. Запись платежа делает PaymentService. */
final class PaymentGrpcService extends PaymentApiGrpc.PaymentApiImplBase {

    private final PaymentService payments;

    PaymentGrpcService(PaymentService payments) {
        this.payments = payments;
    }

    @Override
    public void complete(PaymentRequest request, StreamObserver<PaymentResult> observer) {
        Rpc.reply(observer, () -> {
            PaymentService.Outcome outcome = payments.complete(
                    request.getBookingId(),
                    request.getUserId(),
                    new BigDecimal(request.getAmount()),
                    request.getMethod(),
                    request.getHotelId(),
                    request.getCheckIn(),
                    request.getCheckOut(),
                    request.getTotalRooms()
            );
            payments.publish();
            return PaymentResult.newBuilder()
                    .setPaymentId(outcome.paymentId())
                    .setStatus(outcome.status())
                    .setEventId(outcome.eventId() == null ? "" : outcome.eventId())
                    .build();
        });
    }
}
