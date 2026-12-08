package fr.ynov.order;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.MethodDescriptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GlobalClientInterceptor;
import org.springframework.stereotype.Component;

@Component
@GlobalClientInterceptor
public class DeadlineClientInterceptor implements ClientInterceptor {

    private final Duration deadline;

    public DeadlineClientInterceptor(@Value("${shop.grpc.deadline}") Duration deadline) {
        this.deadline = deadline;
    }

    @Override
    public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(
            MethodDescriptor<ReqT, RespT> method, CallOptions callOptions, Channel next) {
        String service = method.getServiceName();
        if (callOptions.getDeadline() == null
                && ("shop.v1.CatalogService".equals(service) || "shop.v1.InventoryService".equals(service))) {
            callOptions = callOptions.withDeadlineAfter(deadline.toMillis(), TimeUnit.MILLISECONDS);
        }
        return next.newCall(method, callOptions);
    }

}
