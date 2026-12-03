package by.bsuir.platform.contracts;

import io.grpc.BindableService;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ForwardingClientCall;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.AbstractStub;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

/** Общая отправка ошибок gRPC и открытие канала. Бизнес-правила здесь не проверяются. */
public final class Rpc {

    private static final Logger log = LoggerFactory.getLogger(Rpc.class);
    private static final int ATTEMPTS = 3;
    private static final Metadata.Key<String> TOKEN = Metadata.Key.of("x-internal-token", Metadata.ASCII_STRING_MARSHALLER);

    private Rpc() {
    }

    public static Server start(int port, BindableService service, String token) {
        try {
            return ServerBuilder.forPort(port)
                    .addService(ServerInterceptors.intercept(service, guard(token)))
                    .build()
                    .start();
        } catch (IOException ex) {
            throw new IllegalStateException("Не удалось открыть gRPC-порт " + port, ex);
        }
    }

    public static ManagedChannel channel(String host, int port, String token) {
        return ManagedChannelBuilder.forAddress(host, port).usePlaintext().intercept(client(token)).build();
    }

    public static <S extends AbstractStub<S>> S deadline(S stub) {
        return stub.withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    public static <T> T call(Callable<T> action) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                return action.call();
            } catch (StatusRuntimeException ex) {
                last = failure(ex);
                if (attempt == ATTEMPTS || !transientFailure(ex)) {
                    log.warn("gRPC вызов не выполнен, код {}, попытка {}", ex.getStatus().getCode(), attempt);
                    throw last;
                }
                log.warn("Повтор gRPC {}, попытка {}", ex.getStatus().getCode(), attempt);
            } catch (RuntimeException ex) {
                throw failure(ex);
            } catch (Exception ex) {
                throw failure(ex);
            }
        }
        throw last;
    }

    public static <T> void reply(StreamObserver<T> observer, Callable<T> action) {
        try {
            observer.onNext(action.call());
            observer.onCompleted();
        } catch (Exception ex) {
            log.warn("gRPC ответ с ошибкой: {}", ex.toString());
            observer.onError(status(ex));
        }
    }

    public static StatusRuntimeException status(Throwable ex) {
        if (ex instanceof StatusRuntimeException status) {
            return status;
        }
        if (ex instanceof Failures.NotFoundException) {
            return Status.NOT_FOUND.withDescription(ex.getMessage()).asRuntimeException();
        }
        if (ex instanceof Failures.BadRequestException) {
            return Status.INVALID_ARGUMENT.withDescription(ex.getMessage()).asRuntimeException();
        }
        String message = ex.getMessage() == null ? "Ошибка сервиса" : ex.getMessage();
        return Status.INTERNAL.withDescription(message).asRuntimeException();
    }

    public static RuntimeException failure(Throwable ex) {
        if (ex instanceof StatusRuntimeException status) {
            String message = status.getStatus().getDescription();
            if (message == null || message.isBlank()) {
                message = "Сервис недоступен";
            }
            return switch (status.getStatus().getCode()) {
                case NOT_FOUND -> new Failures.NotFoundException(message);
                case INVALID_ARGUMENT -> new Failures.BadRequestException(message);
                default -> status;
            };
        }
        if (ex instanceof RuntimeException runtime) {
            return runtime;
        }
        return new IllegalStateException(ex);
    }

    private static boolean transientFailure(StatusRuntimeException ex) {
        Status.Code code = ex.getStatus().getCode();
        return code == Status.Code.UNAVAILABLE || code == Status.Code.DEADLINE_EXCEEDED;
    }

    private static ServerInterceptor guard(String token) {
        return new ServerInterceptor() {
            @Override
            public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
                    ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
                String given = headers.get(TOKEN);
                if (token == null || token.isBlank() || !token.equals(given)) {
                    log.warn("gRPC {} без внутреннего допуска", call.getMethodDescriptor().getFullMethodName());
                    call.close(Status.UNAUTHENTICATED.withDescription("Нет внутреннего допуска"), new Metadata());
                    return new ServerCall.Listener<>() {
                    };
                }
                log.info("gRPC {}", call.getMethodDescriptor().getFullMethodName());
                return next.startCall(call, headers);
            }
        };
    }

    private static ClientInterceptor client(String token) {
        return new ClientInterceptor() {
            @Override
            public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(
                    MethodDescriptor<ReqT, RespT> method, CallOptions options, Channel next) {
                return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, options)) {
                    @Override
                    public void start(Listener<RespT> responseListener, Metadata headers) {
                        headers.put(TOKEN, token == null ? "" : token);
                        super.start(responseListener, headers);
                    }
                };
            }
        };
    }
}
