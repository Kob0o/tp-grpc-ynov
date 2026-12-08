package fr.ynov.inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import fr.ynov.shop.inventory.v1.GetStockRequest;
import fr.ynov.shop.inventory.v1.InventoryServiceGrpc.InventoryServiceBlockingStub;
import fr.ynov.shop.inventory.v1.InventoryServiceGrpc.InventoryServiceBlockingV2Stub;
import fr.ynov.shop.inventory.v1.ReleaseRequest;
import fr.ynov.shop.inventory.v1.Reservation;
import fr.ynov.shop.inventory.v1.ReserveRequest;
import fr.ynov.shop.inventory.v1.RestockLine;
import fr.ynov.shop.inventory.v1.RestockSummary;
import fr.ynov.shop.inventory.v1.Stock;
import io.grpc.Status;
import io.grpc.StatusException;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.BlockingClientCall;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.grpc.client.ImportGrpcClients;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest
@AutoConfigureTestGrpcTransport
@ImportGrpcClients(types = InventoryServiceBlockingStub.class)
@ImportGrpcClients(types = InventoryServiceBlockingV2Stub.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@ExtendWith(OutputCaptureExtension.class)
class InventoryGrpcServiceTests {

    @Autowired
    private InventoryServiceBlockingStub inventory;

    @Autowired
    private InventoryServiceBlockingV2Stub inventoryV2;

    @Test
    void stockInitial() {
        assertThat(quantity("BOOK-001")).isEqualTo(10);
        assertThat(quantity("BOOK-002")).isEqualTo(3);
        assertThat(quantity("ELEC-001")).isEqualTo(5);
        assertThat(quantity("ELEC-002")).isZero();
        assertThat(quantity("CLOT-001")).isEqualTo(20);
    }

    @Test
    void referenceInconnueVautZero() {
        Stock stock = inventory.getStock(GetStockRequest.newBuilder().setSku("NEW-001").build());

        assertThat(stock.getSku()).isEqualTo("NEW-001");
        assertThat(stock.getQuantity()).isZero();
    }

    @Test
    void referenceVide() {
        assertThatThrownBy(() -> inventory.getStock(GetStockRequest.newBuilder().setSku(" ").build()))
                .isInstanceOf(StatusRuntimeException.class)
                .extracting(error -> ((StatusRuntimeException) error).getStatus().getCode())
                .isEqualTo(Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void reserveEtRelache() {
        Reservation reservation = inventory.reserve(reserve("BOOK-001", 2));

        assertThat(reservation.getReservationId()).isNotBlank();
        assertThat(reservation.getRemaining()).isEqualTo(8);
        assertThat(quantity("BOOK-001")).isEqualTo(8);

        Stock stock = inventory.release(ReleaseRequest.newBuilder()
                .setReservationId(reservation.getReservationId())
                .build());

        assertThat(stock.getQuantity()).isEqualTo(10);
        assertThat(quantity("BOOK-001")).isEqualTo(10);

        assertThatThrownBy(() -> inventory.release(ReleaseRequest.newBuilder()
                .setReservationId(reservation.getReservationId())
                .build()))
                .isInstanceOf(StatusRuntimeException.class)
                .extracting(error -> ((StatusRuntimeException) error).getStatus().getCode())
                .isEqualTo(Status.Code.NOT_FOUND);
        assertThat(quantity("BOOK-001")).isEqualTo(10);
    }

    @Test
    void stockInsuffisant() {
        assertThatThrownBy(() -> inventory.reserve(reserve("BOOK-002", 4)))
                .isInstanceOf(StatusRuntimeException.class)
                .extracting(error -> ((StatusRuntimeException) error).getStatus().getCode())
                .isEqualTo(Status.Code.FAILED_PRECONDITION);
        assertThat(quantity("BOOK-002")).isEqualTo(3);

        assertThatThrownBy(() -> inventory.reserve(reserve("INCONNU", 1)))
                .extracting(error -> ((StatusRuntimeException) error).getStatus().getCode())
                .isEqualTo(Status.Code.FAILED_PRECONDITION);
    }

    @Test
    void demandeIncoherente() {
        assertThatThrownBy(() -> inventory.reserve(reserve("BOOK-001", 0)))
                .extracting(error -> ((StatusRuntimeException) error).getStatus().getCode())
                .isEqualTo(Status.Code.INVALID_ARGUMENT);
        assertThat(quantity("BOOK-001")).isEqualTo(10);
    }

    @Test
    void reservationsSimultanees() throws Exception {
        int threads = 30;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            tasks.add(() -> {
                try {
                    inventory.reserve(reserve("CLOT-001", 1));
                    return true;
                }
                catch (StatusRuntimeException error) {
                    assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.FAILED_PRECONDITION);
                    return false;
                }
            });
        }
        int successes = 0;
        for (Future<Boolean> future : pool.invokeAll(tasks)) {
            if (future.get(5, TimeUnit.SECONDS)) {
                successes++;
            }
        }
        pool.shutdown();
        assertThat(successes).isEqualTo(20);
        assertThat(quantity("CLOT-001")).isZero();
    }

    @Test
    void reapprovisionne() throws Exception {
        BlockingClientCall<RestockLine, RestockSummary> call = inventoryV2.restock();
        call.write(line("ELEC-002", 5));
        call.write(line("ELEC-002", 3));
        call.write(line("NEW-001", 7));
        call.halfClose();

        RestockSummary summary = call.read();

        assertThat(summary.getLineCount()).isEqualTo(3);
        assertThat(summary.getTotalUnits()).isEqualTo(15);
        assertThat(summary.getLevelsList())
                .extracting(Stock::getSku, Stock::getQuantity)
                .containsExactly(tuple("ELEC-002", 8), tuple("NEW-001", 7));
        assertThat(quantity("ELEC-002")).isEqualTo(8);
        assertThat(quantity("NEW-001")).isEqualTo(7);
    }

    @Test
    void reapproIncoherentNeChangeRien() {
        assertThatThrownBy(() -> {
            BlockingClientCall<RestockLine, RestockSummary> call = inventoryV2.restock();
            call.write(line("ELEC-002", 5));
            call.write(line("ELEC-002", 0));
            call.halfClose();
            call.read();
        }).isInstanceOf(StatusException.class)
                .extracting(error -> ((StatusException) error).getStatus().getCode())
                .isEqualTo(Status.Code.INVALID_ARGUMENT);
        assertThat(quantity("ELEC-002")).isZero();
    }

    @Test
    void traceLappel(CapturedOutput output) {
        quantity("BOOK-001");

        assertThat(output).contains("appel GetStock").contains("code=OK");
    }

    private int quantity(String sku) {
        return inventory.getStock(GetStockRequest.newBuilder().setSku(sku).build()).getQuantity();
    }

    private static ReserveRequest reserve(String sku, int quantity) {
        return ReserveRequest.newBuilder().setSku(sku).setQuantity(quantity).build();
    }

    private static RestockLine line(String sku, int quantity) {
        return RestockLine.newBuilder().setSku(sku).setQuantity(quantity).build();
    }

}
