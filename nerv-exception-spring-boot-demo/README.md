# NERV Exception 1.4.0 payment demo

The demo defines a shared error contract for HTTP endpoints, Feign clients, and Kafka consumers. Run the HTTP examples with Java 21+ and Maven 3.9+. Kafka examples also need Docker Compose.

## HTTP and Feign

From this module, start the web application with the Kafka listeners disabled.

```bash
mvn spring-boot:run -Dspring-boot.run.arguments="--spring.kafka.listener.auto-startup=false --debug=false --management.tracing.export.enabled=false"
```

```bash
curl -i http://localhost:8080/payments/123
curl -i http://localhost:8080/payments/404
curl -i http://localhost:8080/payments/timeout
curl -i http://localhost:8080/payments/error
curl -i http://localhost:8080/feign/payments/not-found
```

The four direct payment requests return 200, 404, 504, and 500 respectively. Look for `code`, `category`, and `retryable` in the JSON error body and their corresponding `X-Nerv-Error-*` headers. The timeout returns `PAYMENT_TIMEOUT` with `retryable: true`. The Feign endpoint uses the same process as its downstream provider and exposes the provider's `PAYMENT_NOT_FOUND` business error as HTTP 404.

Validate a request body through the same error handler:

```bash
curl -i http://localhost:8080/payments/validate \
  -H 'Content-Type: application/json' \
  -d '{"reference":"","amountInMinorUnits":0}'
```

The endpoint returns 400 with `VALIDATION_ERROR` and a message for each field in `details.errors`. A nonblank reference and positive amount return 204. The endpoint only validates the sample input.

## Retry a provider call

```bash
curl -fsS http://localhost:8080/feign/retry/reset
curl -fsS http://localhost:8080/feign/retry/timeout
curl -fsS http://localhost:8080/feign/retry/attempts
```

The provider returns a retryable error twice. The Feign decoder turns each failure into a `RetryableException`. Resilience4j retries the call and the third attempt returns `Payment provider succeeded on attempt 3`. The last endpoint returns `3`. The demo shares a counter across callers. Reset it before each walkthrough.

Make retry decisions at the call site. The error code communicates retryability, and the Resilience4j configuration determines the attempt limit and backoff. When adapting this flow to payment writes, use provider idempotency keys before adding retries. Consult `/debug/trace` or `/feign/trace` to inspect Micrometer tracing data.

## Publish a Kafka failure

Stop the HTTP-only instance, then run these commands from this module:

```bash
docker compose up -d --wait
mvn spring-boot:run -Dspring-boot.run.arguments="--debug=false --management.tracing.export.enabled=false"
```

In a second terminal:

```bash
curl -i -X POST http://localhost:8080/kafka/payments/payment-ok
curl -i -X POST http://localhost:8080/kafka/payments/payment-failed/fail
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payments.dlq --from-beginning \
  --property print.key=true --property print.headers=true --timeout-ms 10000
```

`PaymentKafkaConsumer` passes the simulated failure to `NervKafkaErrorHandler`. Observe the structured `NervErrorEvent` and its error-code metadata on `payments.dlq`. Run `docker compose down` when finished.

## Adapt and test

- Implement `NervErrorCode` for domain failures, following `PaymentErrorCode`, and register your enum in `RegistryConfiguration`. Throw `NervException.of(code)` from application code and let the Web integration render the response.
- Follow `PaymentProviderClient` for Feign integration. Change its URL to your provider's address and configure the retry policy for each operation. The caller's HTTP handler produces its own request path and trace fields.
- Follow `PaymentKafkaConsumer` for the Kafka failure handoff. Configure the Kafka serializers and the dead-letter topic suffix in `application.yml`.
- Run `mvn test` in this module. The tests cover the real MVC error handler, Feign error decoder, and Resilience4j policy with a test transport. They also verify the Kafka dead-letter record and headers with a
   test producer. Run the Docker walkthrough to observe actual Kafka delivery.

The demo sets the Spring Cloud compatibility verifier to disabled for its Boot 4.1.0 and Cloud 2025.1.2 pairing. The test suite exercises the integration points described above.
