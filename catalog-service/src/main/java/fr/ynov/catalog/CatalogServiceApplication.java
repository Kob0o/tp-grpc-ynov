package fr.ynov.catalog;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Serveur gRPC du catalogue, port 9091.
 * Les services générés depuis shop-proto se déclarent en beans Spring.
 * Le traçage des appels (méthode, code, durée) se branche par un interceptor,
 * en dehors des méthodes métier.
 */
@SpringBootApplication
public class CatalogServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CatalogServiceApplication.class, args);
    }

}
