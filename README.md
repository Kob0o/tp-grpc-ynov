# TP gRPC — boutique Ynov

Quatre modules Maven, Spring Boot 4.2, JDK 21. Les contrats Protobuf sont compilés dans `shop-proto`, puis consommés par les trois services.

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

Pour le scénario 11, relancer seulement le catalogue avec une pause supérieure à 2 s :

```bash
mvn -pl catalog-service spring-boot:run -Dspring-boot.run.arguments=--shop.catalog.delay=4s
```

La réflexion gRPC est active : `grpcurl -plaintext localhost:9091 list` découvre les services une fois qu'ils sont déclarés.

## Déjà en place

- Contrats `shop/v1` : catalogue, stock (avec release pour annuler une réservation), commandes.
- Prix en centimes (`Money.cents`), pas de double.
- Catalogue : consultation, liste filtrée, données initiales, logs d'appel, pause configurable.
- Stock : quantités initiales, réserver, relâcher, réapprovisionner, pas de stock négatif.
- Commandes : création, relecture, lot, tout ou rien, délai configurable, service en cause dans l'erreur.

## Recette

Les scénarios 1 à 11 de l'énoncé s'enchaînent sur les trois processus, sans les relancer entre deux. Le 10 coupe le catalogue. Le 11 le relance avec `--shop.catalog.delay=4s`.
