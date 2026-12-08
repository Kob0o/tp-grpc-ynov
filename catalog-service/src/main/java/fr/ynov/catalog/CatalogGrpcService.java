package fr.ynov.catalog;

import java.util.LinkedHashMap;
import java.util.Map;

import fr.ynov.shop.catalog.v1.CatalogServiceGrpc;
import fr.ynov.shop.catalog.v1.GetProductRequest;
import fr.ynov.shop.catalog.v1.ListProductsRequest;
import fr.ynov.shop.catalog.v1.Product;
import fr.ynov.shop.v1.Category;
import fr.ynov.shop.v1.Money;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.grpc.server.service.GrpcService;

@GrpcService(blendWithGlobalInterceptors = true)
public class CatalogGrpcService extends CatalogServiceGrpc.CatalogServiceImplBase {

    private final Map<String, Product> products = new LinkedHashMap<>();

    public CatalogGrpcService() {
        add("BOOK-001", "Clean Architecture", Category.CATEGORY_BOOK, 3290);
        add("BOOK-002", "Designing Data-Intensive Applications", Category.CATEGORY_BOOK, 4590);
        add("ELEC-001", "Clavier mécanique", Category.CATEGORY_ELECTRONICS, 8990);
        add("ELEC-002", "Souris sans fil", Category.CATEGORY_ELECTRONICS, 2990);
        add("CLOT-001", "Sweat gRPC", Category.CATEGORY_CLOTHING, 3900);
    }

    @Override
    public void getProduct(GetProductRequest request, StreamObserver<Product> responseObserver) {
        if (request.getSku().isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("La référence est vide")
                    .asRuntimeException());
            return;
        }
        Product product = products.get(request.getSku());
        if (product == null) {
            responseObserver.onError(Status.NOT_FOUND
                    .withDescription("Produit inconnu : " + request.getSku())
                    .asRuntimeException());
            return;
        }
        responseObserver.onNext(product);
        responseObserver.onCompleted();
    }

    @Override
    public void listProducts(ListProductsRequest request, StreamObserver<Product> responseObserver) {
        for (Product product : products.values()) {
            if (request.hasCategory() && product.getCategory() != request.getCategory()) {
                continue;
            }
            responseObserver.onNext(product);
        }
        responseObserver.onCompleted();
    }

    private void add(String sku, String name, Category category, long cents) {
        products.put(sku, Product.newBuilder()
                .setSku(sku)
                .setName(name)
                .setCategory(category)
                .setPrice(Money.newBuilder().setCents(cents).build())
                .build());
    }

}
