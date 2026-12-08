package fr.ynov.order;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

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
import fr.ynov.shop.order.v1.OrderFailure;
import fr.ynov.shop.order.v1.OrderLine;
import fr.ynov.shop.order.v1.OrderLineRequest;
import fr.ynov.shop.order.v1.OrderResult;
import fr.ynov.shop.order.v1.OrderServiceGrpc;
import fr.ynov.shop.v1.Money;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.grpc.server.service.GrpcService;

@GrpcService(blendWithGlobalInterceptors = true)
public class OrderGrpcService extends OrderServiceGrpc.OrderServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(OrderGrpcService.class);

    private final CatalogServiceBlockingStub catalog;

    private final InventoryServiceBlockingStub inventory;

    private final Map<String, Order> orders = new ConcurrentHashMap<>();

    private final AtomicInteger sequence = new AtomicInteger();

    public OrderGrpcService(CatalogServiceBlockingStub catalog, InventoryServiceBlockingStub inventory) {
        this.catalog = catalog;
        this.inventory = inventory;
    }

    @Override
    public void createOrder(CreateOrderRequest request, StreamObserver<Order> responseObserver) {
        try {
            Order order = place(request);
            responseObserver.onNext(order);
            responseObserver.onCompleted();
        }
        catch (OrderCallException error) {
            responseObserver.onError(error.toStatus().asRuntimeException());
        }
    }

    @Override
    public void getOrder(GetOrderRequest request, StreamObserver<Order> responseObserver) {
        if (request.getId().isBlank()) {
            responseObserver.onError(new OrderCallException(Status.Code.INVALID_ARGUMENT, "order", "La commande est vide")
                    .toStatus()
                    .asRuntimeException());
            return;
        }
        Order order = orders.get(request.getId());
        if (order == null) {
            responseObserver.onError(new OrderCallException(Status.Code.NOT_FOUND, "order", "Commande inconnue : " + request.getId())
                    .toStatus()
                    .asRuntimeException());
            return;
        }
        responseObserver.onNext(order);
        responseObserver.onCompleted();
    }

    @Override
    public StreamObserver<CreateOrderRequest> submitOrders(StreamObserver<OrderResult> responseObserver) {
        return new StreamObserver<>() {
            @Override
            public void onNext(CreateOrderRequest request) {
                try {
                    responseObserver.onNext(OrderResult.newBuilder().setOrder(place(request)).build());
                }
                catch (OrderCallException error) {
                    responseObserver.onNext(OrderResult.newBuilder().setFailure(error.toFailure()).build());
                }
                catch (RuntimeException error) {
                    OrderCallException failure = new OrderCallException(Status.Code.INTERNAL, "order",
                            error.getMessage() == null ? "" : error.getMessage());
                    responseObserver.onNext(OrderResult.newBuilder().setFailure(failure.toFailure()).build());
                }
            }

            @Override
            public void onError(Throwable error) {
                log.warn("flux de commandes interrompu");
            }

            @Override
            public void onCompleted() {
                responseObserver.onCompleted();
            }
        };
    }

    private Order place(CreateOrderRequest request) {
        if (request.getCustomer().isBlank()) {
            throw new OrderCallException(Status.Code.INVALID_ARGUMENT, "order", "Le client est vide");
        }
        if (request.getLinesCount() == 0) {
            throw new OrderCallException(Status.Code.INVALID_ARGUMENT, "order", "La commande n'a aucune ligne");
        }
        List<Product> products = new ArrayList<>();
        for (OrderLineRequest line : request.getLinesList()) {
            if (line.getSku().isBlank() || line.getQuantity() <= 0) {
                throw new OrderCallException(Status.Code.INVALID_ARGUMENT, "order", "Ligne de commande incohérente");
            }
            try {
                products.add(catalog.getProduct(GetProductRequest.newBuilder().setSku(line.getSku()).build()));
            }
            catch (StatusRuntimeException error) {
                throw remote(error, "catalog");
            }
        }
        List<Reservation> reserved = new ArrayList<>();
        try {
            for (OrderLineRequest line : request.getLinesList()) {
                reserved.add(reserve(line));
            }
            Order order = toOrder(request, products, reserved);
            orders.put(order.getId(), order);
            return order;
        }
        catch (RuntimeException error) {
            rollback(reserved);
            throw error;
        }
    }

    private Reservation reserve(OrderLineRequest line) {
        try {
            return inventory.reserve(ReserveRequest.newBuilder()
                    .setSku(line.getSku())
                    .setQuantity(line.getQuantity())
                    .build());
        }
        catch (StatusRuntimeException error) {
            throw remote(error, "inventory");
        }
    }

    private void rollback(List<Reservation> reserved) {
        for (int i = reserved.size() - 1; i >= 0; i--) {
            Reservation reservation = reserved.get(i);
            try {
                inventory.release(ReleaseRequest.newBuilder()
                        .setReservationId(reservation.getReservationId())
                        .build());
            }
            catch (StatusRuntimeException error) {
                log.warn("annulation {} impossible", reservation.getReservationId());
            }
        }
    }

    private Order toOrder(CreateOrderRequest request, List<Product> products, List<Reservation> reserved) {
        long total = 0;
        Order.Builder order = Order.newBuilder()
                .setId("cmd-" + sequence.incrementAndGet())
                .setCustomer(request.getCustomer())
                .setStatus("CREEE")
                .setCreatedAt(Instant.now().toString());
        for (int i = 0; i < request.getLinesCount(); i++) {
            OrderLineRequest line = request.getLines(i);
            long unit = products.get(i).getPrice().getCents();
            long lineTotal = unit * line.getQuantity();
            total += lineTotal;
            order.addLines(OrderLine.newBuilder()
                    .setSku(line.getSku())
                    .setQuantity(line.getQuantity())
                    .setProductName(products.get(i).getName())
                    .setUnitPrice(Money.newBuilder().setCents(unit).build())
                    .setLineTotal(Money.newBuilder().setCents(lineTotal).build())
                    .setReservationId(reserved.get(i).getReservationId())
                    .build());
        }
        return order.setTotal(Money.newBuilder().setCents(total).build()).build();
    }

    private static OrderCallException remote(StatusRuntimeException error, String service) {
        String message = error.getStatus().getDescription() == null ? "" : error.getStatus().getDescription();
        return new OrderCallException(error.getStatus().getCode(), service, message);
    }

    private static final class OrderCallException extends RuntimeException {

        private final Status.Code code;

        private final String service;

        private final String detail;

        private OrderCallException(Status.Code code, String service, String detail) {
            this.code = code;
            this.service = service;
            this.detail = detail;
        }

        private Status toStatus() {
            String description = detail == null || detail.isBlank() ? service : service + ": " + detail;
            return Status.fromCode(code).withDescription(description);
        }

        private OrderFailure toFailure() {
            return OrderFailure.newBuilder()
                    .setCode(code.name())
                    .setService(service)
                    .setMessage(detail == null ? "" : detail)
                    .build();
        }

    }

}
