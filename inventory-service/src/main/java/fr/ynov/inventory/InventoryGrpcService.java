package fr.ynov.inventory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import fr.ynov.shop.inventory.v1.GetStockRequest;
import fr.ynov.shop.inventory.v1.InventoryServiceGrpc;
import fr.ynov.shop.inventory.v1.ReleaseRequest;
import fr.ynov.shop.inventory.v1.Reservation;
import fr.ynov.shop.inventory.v1.ReserveRequest;
import fr.ynov.shop.inventory.v1.RestockLine;
import fr.ynov.shop.inventory.v1.RestockSummary;
import fr.ynov.shop.inventory.v1.Stock;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.grpc.server.service.GrpcService;

@GrpcService(blendWithGlobalInterceptors = true)
public class InventoryGrpcService extends InventoryServiceGrpc.InventoryServiceImplBase {

    private final Object lock = new Object();

    private final Map<String, Integer> quantities = new LinkedHashMap<>();

    private final Map<String, Held> reservations = new LinkedHashMap<>();

    private final AtomicInteger sequence = new AtomicInteger();

    public InventoryGrpcService() {
        quantities.put("BOOK-001", 10);
        quantities.put("BOOK-002", 3);
        quantities.put("ELEC-001", 5);
        quantities.put("ELEC-002", 0);
        quantities.put("CLOT-001", 20);
    }

    @Override
    public void getStock(GetStockRequest request, StreamObserver<Stock> responseObserver) {
        if (request.getSku().isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("La référence est vide")
                    .asRuntimeException());
            return;
        }
        int quantity;
        synchronized (lock) {
            quantity = quantities.getOrDefault(request.getSku(), 0);
        }
        responseObserver.onNext(stock(request.getSku(), quantity));
        responseObserver.onCompleted();
    }

    @Override
    public void reserve(ReserveRequest request, StreamObserver<Reservation> responseObserver) {
        if (request.getSku().isBlank() || request.getQuantity() <= 0) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("La demande de réservation est incohérente")
                    .asRuntimeException());
            return;
        }
        Reservation reservation;
        synchronized (lock) {
            int available = quantities.getOrDefault(request.getSku(), 0);
            if (available < request.getQuantity()) {
                responseObserver.onError(Status.FAILED_PRECONDITION
                        .withDescription("Stock insuffisant pour " + request.getSku())
                        .asRuntimeException());
                return;
            }
            int remaining = available - request.getQuantity();
            quantities.put(request.getSku(), remaining);
            String id = "rsv-" + sequence.incrementAndGet();
            reservations.put(id, new Held(request.getSku(), request.getQuantity()));
            reservation = Reservation.newBuilder()
                    .setReservationId(id)
                    .setSku(request.getSku())
                    .setQuantity(request.getQuantity())
                    .setRemaining(remaining)
                    .build();
        }
        responseObserver.onNext(reservation);
        responseObserver.onCompleted();
    }

    @Override
    public void release(ReleaseRequest request, StreamObserver<Stock> responseObserver) {
        if (request.getReservationId().isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("La réservation est vide")
                    .asRuntimeException());
            return;
        }
        Stock stock;
        synchronized (lock) {
            Held held = reservations.remove(request.getReservationId());
            if (held == null) {
                responseObserver.onError(Status.NOT_FOUND
                        .withDescription("Réservation inconnue : " + request.getReservationId())
                        .asRuntimeException());
                return;
            }
            int quantity = quantities.getOrDefault(held.sku(), 0) + held.quantity();
            quantities.put(held.sku(), quantity);
            stock = stock(held.sku(), quantity);
        }
        responseObserver.onNext(stock);
        responseObserver.onCompleted();
    }

    @Override
    public StreamObserver<RestockLine> restock(StreamObserver<RestockSummary> responseObserver) {
        return new StreamObserver<>() {
            private final List<RestockLine> lines = new ArrayList<>();
            private boolean closed;

            @Override
            public void onNext(RestockLine line) {
                if (closed) {
                    return;
                }
                if (line.getSku().isBlank() || line.getQuantity() <= 0) {
                    closed = true;
                    responseObserver.onError(Status.INVALID_ARGUMENT
                            .withDescription("Ligne de réapprovisionnement incohérente")
                            .asRuntimeException());
                    return;
                }
                lines.add(line);
            }

            @Override
            public void onError(Throwable error) {
                closed = true;
            }

            @Override
            public void onCompleted() {
                if (closed) {
                    return;
                }
                closed = true;
                RestockSummary summary;
                synchronized (lock) {
                    int units = 0;
                    Map<String, Integer> touched = new LinkedHashMap<>();
                    for (RestockLine line : lines) {
                        int quantity = quantities.getOrDefault(line.getSku(), 0) + line.getQuantity();
                        quantities.put(line.getSku(), quantity);
                        touched.put(line.getSku(), quantity);
                        units += line.getQuantity();
                    }
                    RestockSummary.Builder builder = RestockSummary.newBuilder()
                            .setLineCount(lines.size())
                            .setTotalUnits(units);
                    touched.forEach((sku, quantity) -> builder.addLevels(stock(sku, quantity)));
                    summary = builder.build();
                }
                responseObserver.onNext(summary);
                responseObserver.onCompleted();
            }
        };
    }

    private static Stock stock(String sku, int quantity) {
        return Stock.newBuilder().setSku(sku).setQuantity(quantity).build();
    }

    private record Held(String sku, int quantity) {
    }

}
