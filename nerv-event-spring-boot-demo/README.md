# NERV Event 2.1.1 order demo

This is an external-consumer acceptance demo for `nerv-event`. Its only primary NERV Event
dependency is `com.czetsuyatech.nerv:nerv-event-spring-boot-starter`. The deliberately separate
`nerv-event-operations-web` dependency supplies its optional management HTTP endpoints; no NERV
dispatcher, repository, producer, client, or other infrastructure bean is declared by this app.

## What it shows

```text
REST POST /orders
       |
   OrderService (@Transactional)
       |-- PostgreSQL demo_order
       `-- NERV EventPublisher -> PostgreSQL nerv_outbox_event
                                      |
                         orders-kafka | -> Kafka order-events -> Inbox -> OrderCreatedHandler
                                      |                                |
                         payments-sqs | <- SQS payment-events <- Outbox
                                                                       |
                                                   Inbox -> PaymentRequestedHandler
```

`OrderCreatedHandler` publishes `PaymentRequested`, so one order proves both routes. Broker
consumption is configured by NERV; the handlers implement only `EventHandler<T>` and have no
Kafka/SQS annotations or imports.

The demo registers two ordered `EventHandlerInterceptor` beans. `EventUserContextInterceptor` creates a simple
ThreadLocal execution context before each handler and restores the prior context in `finally`. `EventContextInterceptor`
snapshots MDC, adds the event ID, type, and optional correlation ID, then restores the complete prior MDC map in
`finally`. They demonstrate the same broker-neutral chain for Kafka, SQS, and scheduled Inbox retry executions without
affecting duplicate handling or acknowledgement behavior.

The app also demonstrates a named multi-client SQS configuration:

- `payments` routes through `account-a` to `payment-events`.
- `notifications` routes through `account-b` to `notification-events`.

Both accounts point at LocalStack for a simple local demo, but they are separate NERV client
identities. Business code never selects or calls an SQS client.

## Prerequisites

- Java 21 and Maven 3.9+
- Docker Compose

The starter-owned LocalStack SQS clients use the standard AWS credentials provider. Set harmless
local values before launching the application.

```bash
export AWS_ACCESS_KEY_ID=test
export AWS_SECRET_ACCESS_KEY=test
```

In PowerShell:

```powershell
$env:AWS_ACCESS_KEY_ID = "test"
$env:AWS_SECRET_ACCESS_KEY = "test"
```

## Start and run

From this module:

```bash
docker compose up -d --wait
docker compose exec localstack awslocal sqs list-queues
mvn spring-boot:run
```

Wait until the queue list shows both `payment-events` and `notification-events`.
The application connects to PostgreSQL at `localhost:5432`, Kafka at `localhost:9092`, and
LocalStack at `localhost:4566`. Flyway creates the current schema with `V1__current_demo_schema.sql`.
It includes the outbox and inbox tables, claim fencing, ordering keys, and the demo order table. Start with an empty
`nervevent` schema. Allow up to several minutes for both broker hops with the default local polling intervals.

## Create orders

Normal flow:

```bash
curl -i -X POST http://localhost:8080/orders -H "Content-Type: application/json" -d '{"customerId":"CUST-001"}'
```

Retryable payment flow:

```bash
curl -i -X POST http://localhost:8080/orders -H "Content-Type: application/json" -d '{"customerId":"RETRY-ONCE"}'
```

The payment handler throws public `EventRetryableException` once for this customer. Its durable
Inbox row transitions `PROCESSING -> RETRY_PENDING -> PROCESSING -> PROCESSED` through NERV's
normal `InboxRetryDispatcher`; it is not resent through Kafka or SQS.

Terminal failure:

```bash
curl -i -X POST http://localhost:8080/orders -H "Content-Type: application/json" -d '{"customerId":"FAIL-PERMANENT"}'
```

This handler throws a normal exception, creating a durable `FAILED` inbox row. To recover the
event, keep the Compose services running and restart the application:

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--nerv.demo.allow-permanent-failure-recovery=true
```

Retry the failed payment's event ID using the operations endpoint below. The endpoint moves the
existing inbox row to `RETRY_PENDING` so the inbox dispatcher can run the handler again.

## Operations web and payload safety

Operations web is intentionally enabled at `/management/nerv-event`; payloads remain hidden by
default (`nerv.event.operations.web.payload.enabled=false`).

```bash
curl http://localhost:8080/management/nerv-event/outbox
curl 'http://localhost:8080/management/nerv-event/inbox?status=FAILED'
curl -X POST http://localhost:8080/management/nerv-event/inbox/EVENT_ID/retry
curl http://localhost:8080/actuator/health
curl http://localhost:8080/actuator/metrics
```

Enable payloads only for controlled local troubleshooting with
`--nerv.event.operations.web.payload.enabled=true`. The starter provides NERV observability; this
demo merely exposes the standard Actuator health and metrics endpoints. Trace context can propagate
when the application has tracing enabled, but no collector or OTLP exporter is required to start it.

## Inspect PostgreSQL

```bash
docker compose exec postgres psql -U nerv -d nerv_examples
```

Set the search path before querying the tables:

```sql
SET search_path TO nervevent;
SELECT * FROM nerv_outbox_event ORDER BY created_at DESC;
SELECT * FROM nerv_inbox_event ORDER BY received_at DESC;
SELECT * FROM nerv_inbox_event WHERE status = 'RETRY_PENDING';
SELECT * FROM nerv_inbox_event WHERE status = 'FAILED';
SELECT * FROM demo_order ORDER BY created_at DESC;
```

## Adapt the order flow

1. Define a payload and a stable event type. Follow `OrderCreated` and `OrderService`. Generate a fresh event ID and carry the order ID as the correlation ID across the workflow.
2. Call `EventPublisher.publish` inside the same transaction as the business write. Specify the logical destination and an ordering key. In this demo the order ID is also the ordering key, so different orders use different keys.
3. Map the logical destination to Kafka or a named SQS destination in `application.yml`. Register an `EventHandler<T>` bean for each event type. `OrderCreatedHandler` publishes a new payment event with its own ID while preserving the original correlation ID.
4. Throw `EventRetryableException` for a transient handler failure and configure the inbox retry policy. The demo uses an in-memory set to inject the first failure per event ID. Restarting the app resets that injection state.
5. Use the order ID from the POST response to match the `correlation_id` in both inbox rows. For a failed payment, use the payment inbox event ID for recovery.

## Acceptance tests

The default build compiles the acceptance tests without requiring Docker. Run the PostgreSQL
and Kafka/SQS acceptance tests (Docker is required):

```bash
mvn clean verify -Pintegration-tests
```

It verifies that `OrderService.createOrder()` commits an order and its starter-managed outbox row
together, while `createOrderThenFail()` rolls back both. It also exercises lease-expiration
fencing through the public `OutboxService`: a reclaimed row receives a newer claim version, and
the stale worker can no longer reschedule it. The running Compose flow is the end-to-end Kafka and
SQS acceptance path; inspect the Inbox rows to verify `OrderCreated` and `PaymentRequested` are
`PROCESSED`.

Inspect the declared dependencies (the internals shown below the starter are transitive only):

```bash
mvn dependency:tree -Dincludes=com.czetsuyatech.nerv
```

## Stop the infrastructure

```bash
docker compose down
```

NERV manages transactional handler/inbox completion and validates outbox dispatcher configuration at startup.
The Docker-free tests cover the application handlers and interceptor cleanup. The acceptance profile shortens polling
intervals and requires Docker.
