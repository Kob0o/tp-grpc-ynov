package fr.ynov.order;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Serveur gRPC des commandes, port 9093. Client du catalogue et du stock.
 * Les services générés depuis shop-proto se déclarent en beans Spring.
 * Le traçage des appels (méthode, code, durée) se branche par un interceptor,
 * en dehors des méthodes métier.
 */
@SpringBootApplication
public class OrderServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderServiceApplication.class, args);
    }

}
