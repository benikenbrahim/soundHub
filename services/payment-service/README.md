# Payment Service

Payment consumes requests from [Order Service](../order-service/README.md)
through RabbitMQ. A local simulator approves payments by default. No money moves.
For a decline, set `PAYMENT_SIMULATE_FAILURE=true` in the root `.env` and run
`docker compose up -d --no-deps payment-service`. This affects all requests
processed while enabled. Set it back to `false` and repeat the command to restore approvals.

## RabbitMQ messages

Both services declare the durable queues and topic exchanges at startup.
The [version 1 JSON schema](../../contracts/asyncapi/schemas/payment-message-v1.schema.json)
describes the payloads. Both Maven builds include the shared contract and
RabbitMQ adapters from [payment-messaging](../payment-messaging).

| Message | Exchange | Routing key | Queue |
| --- | --- | --- | --- |
| PaymentRequested | `soundhub.commands` | `payment.command.requested.v1` | `payment.requests.v1` |
| PaymentSucceeded | `soundhub.events` | `payment.event.succeeded.v1` | `order.payment-results.v1` |
| PaymentFailed | `soundhub.events` | `payment.event.failed.v1` | `order.payment-results.v1` |

Each message has a unique `messageId`. The `correlationId` is the order ID.
Both IDs also travel as AMQP properties. Results include the command's
`messageId` as `requestId` and identify the payment with `paymentId`.
A decline produces `PaymentFailed` with a `failureReason`.

## Delivery and retries

Each service saves its outgoing message in `payment_outbox` in the same database
transaction as its order or payment. A worker polls every 500 ms and marks a
message published after RabbitMQ confirms it and routes it to a queue.
Unconfirmed or returned messages remain pending for another attempt after five seconds.

Delivery is at least once. Payment claims the order ID and request ID before
calling the simulator. Unique constraints prevent a second payment for the
same order. Order applies the matching result once and ignores redelivery.

If a listener fails, it tries up to three times in total. RabbitMQ sends rejected
messages through the direct exchange `soundhub.dlx` using the source queue name
as the routing key. Inspect `payment.requests.v1.dlq` or
`order.payment-results.v1.dlq` in the [RabbitMQ console](http://localhost:15672).
An order awaiting a result stays `ACCEPTED` during technical failures.

## Configuration

The application listens on port `8083`.

- `PAYMENT_DB_PASSWORD` comes from the repository’s root `.env`.
  `PAYMENT_DB_URL` and `PAYMENT_DB_USER` default to
  `jdbc:postgresql://localhost:5433/payment_db` and `payment_user`.
- Flyway applies the migrations in `src/main/resources/db/migration`.
- RabbitMQ uses the root `.env` settings `RABBITMQ_DEFAULT_USER`,
  `RABBITMQ_DEFAULT_PASS`, and `RABBITMQ_DEFAULT_VHOST`. You can override them
  with `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, and `RABBITMQ_VHOST`.
  The host, port, and virtual host default to `localhost`, `5672`, and `soundhub`.

## Build, test, and run

From the repository root, use Bash with `JAVA_HOME` pointing to a JDK 21
installation.

```bash
cd services/payment-service
./mvnw verify
```

The tests use H2 and a simulated broker. To start the executable JAR, make
sure PostgreSQL and RabbitMQ are reachable from your machine,
then load the project’s trusted, Bash-compatible `.env` from the service directory.

```bash
set +x
set -a
source ../../.env
set +a
java -jar target/payment-service-0.0.1-SNAPSHOT.jar
```

Check the local service from another terminal.

```bash
curl -fsS http://localhost:8083/actuator/health
```

A healthy service returns HTTP 200 with `{"status":"UP"}`. The health check
includes PostgreSQL and RabbitMQ and hides component details. You can also query
`/actuator/info` and `/actuator/metrics` on the same port.
