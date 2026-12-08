package fr.ynov.catalog;

import java.time.Duration;

import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.stereotype.Component;

@Component
@GlobalServerInterceptor
public class CatalogDelayInterceptor implements ServerInterceptor {

    private final Duration delay;

    public CatalogDelayInterceptor(@Value("${shop.catalog.delay:0s}") Duration delay) {
        this.delay = delay;
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
        if (!delay.isZero() && !delay.isNegative()) {
            try {
                Thread.sleep(delay.toMillis());
            }
            catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                call.close(Status.CANCELLED.withDescription("pause interrompue"), new Metadata());
                return new ServerCall.Listener<>() {
                };
            }
        }
        return next.startCall(call, headers);
    }

}
