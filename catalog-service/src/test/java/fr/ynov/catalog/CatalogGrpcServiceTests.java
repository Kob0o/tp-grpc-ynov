package fr.ynov.catalog;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import fr.ynov.shop.catalog.v1.CatalogServiceGrpc.CatalogServiceBlockingStub;
import fr.ynov.shop.catalog.v1.GetProductRequest;
import fr.ynov.shop.catalog.v1.ListProductsRequest;
import fr.ynov.shop.catalog.v1.Product;
import fr.ynov.shop.v1.Category;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.grpc.client.ImportGrpcClients;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@AutoConfigureTestGrpcTransport
@ImportGrpcClients(types = CatalogServiceBlockingStub.class)
@ExtendWith(OutputCaptureExtension.class)
class CatalogGrpcServiceTests {

    @Autowired
    private CatalogServiceBlockingStub catalog;

    @Test
    void consulteUnProduit() {
        Product product = catalog.getProduct(GetProductRequest.newBuilder().setSku("BOOK-001").build());

        assertThat(product.getName()).isEqualTo("Clean Architecture");
        assertThat(product.getCategory()).isEqualTo(Category.CATEGORY_BOOK);
        assertThat(product.getPrice().getCents()).isEqualTo(3290);
    }

    @Test
    void produitInconnu() {
        assertThatThrownBy(() -> catalog.getProduct(GetProductRequest.newBuilder().setSku("NOPE").build()))
                .isInstanceOf(StatusRuntimeException.class)
                .extracting(error -> ((StatusRuntimeException) error).getStatus().getCode())
                .isEqualTo(Status.Code.NOT_FOUND);
    }

    @Test
    void referenceVide() {
        assertThatThrownBy(() -> catalog.getProduct(GetProductRequest.newBuilder().setSku("  ").build()))
                .isInstanceOf(StatusRuntimeException.class)
                .extracting(error -> ((StatusRuntimeException) error).getStatus().getCode())
                .isEqualTo(Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void listeLesLivres() {
        List<Product> books = collect(catalog.listProducts(
                ListProductsRequest.newBuilder().setCategory(Category.CATEGORY_BOOK).build()));

        assertThat(books).extracting(Product::getSku).containsExactly("BOOK-001", "BOOK-002");
    }

    @Test
    void listeToutSansFiltre() {
        List<Product> products = collect(catalog.listProducts(ListProductsRequest.getDefaultInstance()));

        assertThat(products).hasSize(5);
    }

    @Test
    void traceLappel(CapturedOutput output) {
        catalog.getProduct(GetProductRequest.newBuilder().setSku("ELEC-001").build());

        assertThat(output).contains("appel GetProduct").contains("code=OK");
    }

    private static List<Product> collect(Iterator<Product> iterator) {
        List<Product> products = new ArrayList<>();
        iterator.forEachRemaining(products::add);
        return products;
    }

}
