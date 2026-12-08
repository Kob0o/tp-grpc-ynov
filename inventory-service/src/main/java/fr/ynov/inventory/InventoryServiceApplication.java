package fr.ynov.inventory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Serveur gRPC du stock, port 9092.
 * Les services générés depuis shop-proto se déclarent en beans Spring.
 * Le traçage des appels (méthode, code, durée) se branche par un interceptor,
 * en dehors des méthodes métier.
 */
@SpringBootApplication
public class InventoryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(InventoryServiceApplication.class, args);
    }

}
