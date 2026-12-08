package fr.ynov.order;

import fr.ynov.shop.catalog.v1.CatalogServiceGrpc;
import fr.ynov.shop.inventory.v1.InventoryServiceGrpc;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.grpc.client.ImportGrpcClients;

/**
 * Serveur gRPC des commandes, port 9093. Client du catalogue et du stock.
 * Les services générés depuis shop-proto se déclarent en beans Spring.
 * Le traçage des appels (méthode, code, durée) se branche par un interceptor,
 * en dehors des méthodes métier.
 */
@SpringBootApplication
@ImportGrpcClients(target = "catalog", types = CatalogServiceGrpc.CatalogServiceBlockingStub.class)
@ImportGrpcClients(target = "inventory", types = InventoryServiceGrpc.InventoryServiceBlockingStub.class)
public class OrderServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderServiceApplication.class, args);
    }

}
