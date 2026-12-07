# Verification

Verified with Java 25 and Spring Boot 4.1.0. Maven dependency resolution selected Persistence 2.0.0, Exception 1.4.0, Audit 2.1.0, and Event 2.1.1.

```bash
mvn -o -Pintegration-tests clean verify
```

The reactor passed 37 tests in the default suite and 6 Docker acceptance tests, with no failures, errors, or skips.

- **Persistence** uses an H2 database and the real JPA and MVC configuration to verify generated UUIDs, audit metadata, filtered projections, slice boundaries, input validation, and stale-version rejection.
- **Exception** verifies HTTP error codes, headers, field validation, Feign error decoding, and the three-attempt Resilience4j call. The Feign test uses a test transport. The Kafka tests verify the dead-letter record and headers with a test producer.
- **Audit** verifies horizontal before-and-after snapshots through the audit operations endpoint on H2. The PostgreSQL acceptance test verifies fresh vertical migrations, writes, and reads.
- **Event** verifies handler routing, correlation and ordering keys, retry classification, and interceptor context cleanup. The acceptance tests verify PostgreSQL transaction boundaries and lease fencing, Kafka-to-SQS delivery, durable retries, and recovery of an existing failed inbox event.

The Docker tests use isolated PostgreSQL, Kafka, and LocalStack services. Run the Exception module's Kafka walkthrough to observe its standalone broker flow.
