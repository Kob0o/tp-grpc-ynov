# TP gRPC — boutique Ynov

Quatre modules Maven, Spring Boot 4.2, JDK 21. Les contrats Protobuf sont compilés dans `shop-proto`, puis consommés par les trois services. La logique métier de l'énoncé reste à écrire dans ces modules.

| Module | Rôle | Port gRPC |
|---|---|---|
| `shop-proto` | Contrats `.proto` (`shop/v1`) | — |
| `catalog-service` | Produits | 9091 |
| `inventory-service` | Stock | 9092 |
| `order-service` | Commandes, client des deux autres | 9093 |

L'énoncé est dans `TP-gRPC-Spring-enonce-v1.1.md`.

## Prérequis

JDK 21, Maven 3.9+, et `grpcurl` pour la recette.

## Compiler et tester

Depuis la racine :

```bash
mvn verify
```

Les tests démarrent le contexte sans ouvrir de port réseau. Pour n'installer que les contrats dans le dépôt Maven local :

```bash
mvn -pl shop-proto install
```

Après une modification d'un `.proto`, relancer cette installation. Les services n'ont pas à être modifiés pour republier le contrat.

## Démarrer

Trois terminaux, dans l'ordre catalogue, stock, commandes :

```bash
mvn -pl catalog-service spring-boot:run
mvn -pl inventory-service spring-boot:run
mvn -pl order-service spring-boot:run
```

La réflexion gRPC est active : `grpcurl -plaintext localhost:9091 list` découvre les services une fois qu'ils sont déclarés.

## Où continuer

- `shop-proto/src/main/proto/shop/v1/` : messages et RPC (unary, server streaming, client streaming, bidirectional).
- Chaque service : beans qui étendent les classes générées, données initiales, codes de statut.
- `order-service` : canaux `catalog` et `inventory` déjà configurés, délai `shop.grpc.deadline`.
- Un interceptor de serveur pour tracer méthode, code et durée, sans toucher aux méthodes métier.
