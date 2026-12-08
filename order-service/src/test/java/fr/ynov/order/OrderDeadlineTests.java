package fr.ynov.order;

import fr.ynov.shop.catalog.v1.CatalogServiceGrpc;
import fr.ynov.shop.catalog.v1.GetProductRequest;
import fr.ynov.shop.catalog.v1.Product;
import fr.ynov.shop.order.v1.CreateOrderRequest;
import fr.ynov.shop.order.v1.OrderLineRequest;
import fr.ynov.shop.order.v1.OrderServiceGrpc.OrderServiceBlockingStub;
import fr.ynov.shop.v1.Money;
import io.grpc.Context;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.grpc.client.ImportGrpcClients;
import org.springframework.grpc.server.service.GrpcService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "shop.grpc.deadline=300ms")
@AutoConfigureTestGrpcTransport
@Import(OrderDeadlineTests.SlowCatalog.class)
@ImportGrpcClients(types = OrderServiceBlockingStub.class)
class OrderDeadlineTests {

    @Autowired
    private OrderServiceBlockingStub orders;

    @Test
    void catalogueTropLent() {
        CreateOrderRequest request = CreateOrderRequest.newBuilder()
                .setCustomer("Ada")
                .addLines(OrderLineRequest.newBuilder().setSku("BOOK-001").setQuantity(1).build())
                .build();
        long start = System.nanoTime();
        assertThatThrownBy(() -> orders.createOrder(request))
                .isInstanceOf(StatusRuntimeException.class)
                .satisfies(error -> {
                    Status status = ((StatusRuntimeException) error).getStatus();
                    assertThat(status.getCode()).isEqualTo(Status.Code.DEADLINE_EXCEEDED);
                    assertThat(status.getDescription()).contains("catalog");
                });
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertThat(elapsedMs).isLessThan(1200);
    }

    @GrpcService
    static class SlowCatalog extends CatalogServiceGrpc.CatalogServiceImplBase {

        @Override
        public void getProduct(GetProductRequest request, StreamObserver<Product> responseObserver) {
            try {
                for (int i = 0; i < 30 && !Context.current().isCancelled(); i++) {
                    Thread.sleep(50);
                }
            }
            catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                return;
            }
            if (Context.current().isCancelled()) {
                return;
            }
            responseObserver.onNext(Product.newBuilder()
                    .setSku("BOOK-001")
                    .setName("Clean Architecture")
                    .setPrice(Money.newBuilder().setCents(3290).build())
                    .build());
            responseObserver.onCompleted();
        }

    }

}
