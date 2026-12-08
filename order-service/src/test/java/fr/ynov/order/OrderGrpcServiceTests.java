package fr.ynov.order;

import fr.ynov.shop.catalog.v1.CatalogServiceGrpc.CatalogServiceBlockingStub;
import fr.ynov.shop.catalog.v1.GetProductRequest;
import fr.ynov.shop.catalog.v1.Product;
import fr.ynov.shop.inventory.v1.InventoryServiceGrpc.InventoryServiceBlockingStub;
import fr.ynov.shop.inventory.v1.ReleaseRequest;
import fr.ynov.shop.inventory.v1.Reservation;
import fr.ynov.shop.inventory.v1.ReserveRequest;
import fr.ynov.shop.order.v1.CreateOrderRequest;
import fr.ynov.shop.order.v1.GetOrderRequest;
import fr.ynov.shop.order.v1.Order;
import fr.ynov.shop.order.v1.OrderLineRequest;
import fr.ynov.shop.order.v1.OrderResult;
import fr.ynov.shop.order.v1.OrderServiceGrpc.OrderServiceBlockingStub;
import fr.ynov.shop.order.v1.OrderServiceGrpc.OrderServiceBlockingV2Stub;
import fr.ynov.shop.v1.Money;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.BlockingClientCall;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.grpc.client.ImportGrpcClients;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureTestGrpcTransport
@ImportGrpcClients(types = OrderServiceBlockingStub.class)
@ImportGrpcClients(types = OrderServiceBlockingV2Stub.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class OrderGrpcServiceTests {

    @Autowired
    private OrderServiceBlockingStub orders;

    @Autowired
    private OrderServiceBlockingV2Stub ordersV2;

    @MockitoBean
    private CatalogServiceBlockingStub catalog;

    @MockitoBean
    private InventoryServiceBlockingStub inventory;

    @BeforeEach
    void prepare() {
        when(catalog.getProduct(any())).thenAnswer(invocation -> {
            GetProductRequest request = invocation.getArgument(0);
            return switch (request.getSku()) {
                case "BOOK-001" -> product("BOOK-001", "Clean Architecture", 3290);
                case "BOOK-002" -> product("BOOK-002", "Designing Data-Intensive Applications", 4590);
                case "ELEC-001" -> product("ELEC-001", "Clavier mécanique", 8990);
                default -> throw Status.NOT_FOUND.withDescription("Produit inconnu").asRuntimeException();
            };
        });
        when(inventory.reserve(any())).thenAnswer(invocation -> {
            ReserveRequest request = invocation.getArgument(0);
            if ("BOOK-002".equals(request.getSku()) && request.getQuantity() >= 5) {
                throw Status.FAILED_PRECONDITION.withDescription("Stock insuffisant").asRuntimeException();
            }
            return Reservation.newBuilder()
                    .setReservationId("rsv-" + request.getSku())
                    .setSku(request.getSku())
                    .setQuantity(request.getQuantity())
                    .setRemaining(1)
                    .build();
        });
    }

    @Test
    void creeUneCommande() {
        Order order = orders.createOrder(order("Ada", line("BOOK-001", 2), line("ELEC-001", 1)));

        assertThat(order.getId()).isEqualTo("cmd-1");
        assertThat(order.getCustomer()).isEqualTo("Ada");
        assertThat(order.getStatus()).isEqualTo("CREEE");
        assertThat(order.getCreatedAt()).isNotBlank();
        assertThat(order.getTotal().getCents()).isEqualTo(15570);
        assertThat(order.getLines(0).getProductName()).isEqualTo("Clean Architecture");
        assertThat(order.getLines(0).getUnitPrice().getCents()).isEqualTo(3290);
        assertThat(order.getLines(0).getLineTotal().getCents()).isEqualTo(6580);
        assertThat(order.getLines(0).getReservationId()).isEqualTo("rsv-BOOK-001");
        assertThat(order.getLines(1).getLineTotal().getCents()).isEqualTo(8990);

        assertThat(orders.getOrder(GetOrderRequest.newBuilder().setId(order.getId()).build())).isEqualTo(order);
    }

    @Test
    void commandeInconnue() {
        assertThatThrownBy(() -> orders.getOrder(GetOrderRequest.newBuilder().setId("cmd-404").build()))
                .isInstanceOf(StatusRuntimeException.class)
                .extracting(error -> ((StatusRuntimeException) error).getStatus().getCode())
                .isEqualTo(Status.Code.NOT_FOUND);
    }

    @Test
    void produitInconnuVientDuCatalogue() {
        assertThatThrownBy(() -> orders.createOrder(order("Ada", line("NOPE", 1))))
                .isInstanceOf(StatusRuntimeException.class)
                .satisfies(error -> {
                    Status status = ((StatusRuntimeException) error).getStatus();
                    assertThat(status.getCode()).isEqualTo(Status.Code.NOT_FOUND);
                    assertThat(status.getDescription()).contains("catalog");
                });
        verify(inventory, never()).reserve(any());
    }

    @Test
    void uneLigneEnEchecNeReserveRien() {
        assertThatThrownBy(() -> orders.createOrder(order("Ada", line("BOOK-001", 1), line("BOOK-002", 5))))
                .isInstanceOf(StatusRuntimeException.class)
                .satisfies(error -> {
                    Status status = ((StatusRuntimeException) error).getStatus();
                    assertThat(status.getCode()).isEqualTo(Status.Code.FAILED_PRECONDITION);
                    assertThat(status.getDescription()).contains("inventory");
                });
        verify(inventory).release(ReleaseRequest.newBuilder().setReservationId("rsv-BOOK-001").build());
        assertThatThrownBy(() -> orders.getOrder(GetOrderRequest.newBuilder().setId("cmd-1").build()))
                .extracting(error -> ((StatusRuntimeException) error).getStatus().getCode())
                .isEqualTo(Status.Code.NOT_FOUND);
    }

    @Test
    void commandeSansLigne() {
        assertThatThrownBy(() -> orders.createOrder(CreateOrderRequest.newBuilder().setCustomer("Ada").build()))
                .isInstanceOf(StatusRuntimeException.class)
                .satisfies(error -> {
                    Status status = ((StatusRuntimeException) error).getStatus();
                    assertThat(status.getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
                    assertThat(status.getDescription()).contains("order");
                });
        verify(catalog, never()).getProduct(any());
    }

    @Test
    void catalogueIndisponible() {
        doThrow(Status.UNAVAILABLE.withDescription("connexion refusée").asRuntimeException())
                .when(catalog).getProduct(any());

        assertThatThrownBy(() -> orders.createOrder(order("Ada", line("BOOK-001", 1))))
                .satisfies(error -> {
                    Status status = ((StatusRuntimeException) error).getStatus();
                    assertThat(status.getCode()).isEqualTo(Status.Code.UNAVAILABLE);
                    assertThat(status.getDescription()).contains("catalog");
                });
    }

    @Test
    void lotContinueApresUneErreur() throws Exception {
        BlockingClientCall<CreateOrderRequest, OrderResult> call = ordersV2.submitOrders();
        call.write(order("Ada", line("ELEC-001", 1)));
        call.write(CreateOrderRequest.newBuilder().setCustomer("Ada").build());
        call.write(order("Ada", line("BOOK-001", 1)));
        call.halfClose();

        OrderResult ok = call.read();
        OrderResult ko = call.read();
        OrderResult encore = call.read();

        assertThat(ok.hasOrder()).isTrue();
        assertThat(ok.getOrder().getTotal().getCents()).isEqualTo(8990);
        assertThat(ko.hasFailure()).isTrue();
        assertThat(ko.getFailure().getCode()).isEqualTo("INVALID_ARGUMENT");
        assertThat(ko.getFailure().getService()).isEqualTo("order");
        assertThat(encore.hasOrder()).isTrue();
        assertThat(encore.getOrder().getId()).isNotEqualTo(ok.getOrder().getId());
    }

    private static CreateOrderRequest order(String customer, OrderLineRequest... lines) {
        CreateOrderRequest.Builder builder = CreateOrderRequest.newBuilder().setCustomer(customer);
        for (OrderLineRequest line : lines) {
            builder.addLines(line);
        }
        return builder.build();
    }

    private static OrderLineRequest line(String sku, int quantity) {
        return OrderLineRequest.newBuilder().setSku(sku).setQuantity(quantity).build();
    }

    private static Product product(String sku, String name, long cents) {
        return Product.newBuilder()
                .setSku(sku)
                .setName(name)
                .setPrice(Money.newBuilder().setCents(cents).build())
                .build();
    }

}
