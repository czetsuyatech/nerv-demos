# NERV Demos

Four runnable Spring Boot 4.1.0 applications demonstrate how to integrate the NERV libraries.

- [Persistence 2.0.0](nerv-persistence-spring-boot-demo/README.md) builds a product catalog with UUID entities, JPA auditing, dynamic filters, and projected slices. Start here for a demo that needs only Java and Maven.
- [Exception 1.4.0](nerv-exception-spring-boot-demo/README.md) maps payment failures to a shared HTTP error contract, retries a Feign call, and publishes a Kafka dead-letter event.
- [Audit 2.1.0](nerv-audit-spring-boot-audit-trail-demo/README.md) records field changes and Envers revision snapshots for a user profile.
- [Event 2.1.1](nerv-event-spring-boot-demo/README.md) sends an order through a transactional outbox, Kafka, and SQS, then demonstrates durable inbox retry and recovery.

## Build and test

Install JDK 25 and Maven 3.9+. The catalog needs Java 25 for Persistence 2.0.0. The other modules still compile for Java 21 and can run individually on that JDK.

From the repository root, check that Maven is running on JDK 25 and build the reactor.

```bash
mvn -v
mvn clean verify
```

Run PostgreSQL, Kafka, and LocalStack acceptance tests with a running Docker engine.

```bash
mvn -Pintegration-tests clean verify
```

The acceptance tests use isolated databases and brokers. See [verification](VERIFICATION.md) for the coverage and latest results.

## Run the catalog

```bash
mvn -pl nerv-persistence-spring-boot-demo spring-boot:run
curl http://localhost:8083/products
```

Follow the module guides to create data and try the other workflows. Audit and Event initialize fresh demo schemas with Liquibase and Flyway. Use separate empty schemas when switching audit strategies or following a previous version's setup. Run the broker demos one at a time with their default configuration, since both use Kafka port 9092 and HTTP port 8080.
