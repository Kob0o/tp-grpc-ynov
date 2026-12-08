package fr.ynov.catalog;

import fr.ynov.shop.catalog.v1.CatalogServiceGrpc.CatalogServiceBlockingStub;
import fr.ynov.shop.catalog.v1.GetProductRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.grpc.client.ImportGrpcClients;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "shop.catalog.delay=250ms")
@AutoConfigureTestGrpcTransport
@ImportGrpcClients(types = CatalogServiceBlockingStub.class)
class CatalogDelayTests {

    @Autowired
    private CatalogServiceBlockingStub catalog;

    @Test
    void chaqueAppelAttendLaPause() {
        long start = System.nanoTime();
        catalog.getProduct(GetProductRequest.newBuilder().setSku("BOOK-001").build());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(elapsedMs).isGreaterThanOrEqualTo(200);
    }

}
