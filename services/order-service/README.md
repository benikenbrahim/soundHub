# Order Service

`POST /api/v1/orders` accepts one track ID. Order asks Catalog for the current
track and accepts a purchase only when the track is **PUBLISHED** and
**PREMIUM**. Free tracks don't need a purchase. A successful request saves
one order and a `PaymentRequested` command together in `order_db`.
[Payment Service](../payment-service/README.md) processes the command
asynchronously through RabbitMQ using a simulated payment processor.

## Try it through Docker Compose

From the repository root, keep your existing `.env`. On a fresh checkout,
run `cp .env.example .env` and replace the example passwords. Start the
backend and create a premium draft.

```bash
docker compose up -d --build --wait
base=http://127.0.0.1:8090/api/v1
curl -i -H 'Content-Type: application/json' \
  -d '{"title":"Night Session","artist":"Mia Evans","genre":"Jazz","classification":"PREMIUM"}' \
  "$base/tracks"
```

Copy the track's `id` into the command below. Publish the draft, then order it.

```bash
id=REPLACE_WITH_THE_TRACK_UUID
curl -i -X POST "$base/tracks/$id/publish"
curl -i -H 'Content-Type: application/json' \
  -d "{\"trackId\":\"$id\"}" "$base/orders"
```

A successful response returns HTTP 201 with `id`, `trackId`, `status` set to
`ACCEPTED`, and `createdAt`. Each successful POST creates a separate order.
Catalog is checked on every request. Later track edits do not change existing orders.

Use the order ID to check the payment result.

```bash
order_id=REPLACE_WITH_THE_ORDER_UUID
curl -fsS "$base/orders/$order_id"
```

`GET /api/v1/orders/{id}` returns the current order or HTTP 404 for an unknown ID.
New orders stay `ACCEPTED` until a matching event changes the status to
`PAID` or `PAYMENT_FAILED`. Older orders without a payment request remain unchanged.

### Order creation errors

| HTTP status | Meaning |
| --- | --- |
| 400 | The request has a missing or malformed track UUID. |
| 404 | Catalog could not find that track. |
| 409 | The track is a draft, archived or free. |
| 502 | Catalog returned an unexpected response, such as a mismatched ID. |
| 503 | Order could not reach Catalog or Catalog reported a server error. |
| 504 | The Catalog lookup timed out. |

None of these validation failures create an order.

## Configuration

| Environment variable | Local default | Compose default |
| --- | --- | --- |
| `CATALOG_SERVICE_URL` | `http://localhost:8081` | `http://catalog-service:8081` |
| `CATALOG_CONNECT_TIMEOUT` | `2s` | `2s` |
| `CATALOG_READ_TIMEOUT` | `3s` | `3s` |

Use a base URL without an API path and positive durations such as `500ms` or
`3s`. Compose passes the Catalog URL to both Order and the gateway.
`ORDER_SERVICE_URL` controls the gateway's destination for orders.

Order listens on port `8082`. Local defaults are
`jdbc:postgresql://localhost:5433/order_db` and `order_user`. Override them with
`ORDER_DB_URL` and `ORDER_DB_USER`. Keep `ORDER_DB_PASSWORD`
and the existing RabbitMQ credentials in the root `.env`. Actuator checks the
database and broker. Order handles Catalog availability on each request.

## Test and run with Java 21

From the repository root with `JAVA_HOME` set to JDK 21, run the Maven wrapper.
Tests use an isolated H2 database and a local HTTP stub for Catalog.

```bash
cd services/order-service
./mvnw clean verify
```

To run Order directly, start PostgreSQL and RabbitMQ, then run Catalog locally
on port 8081 or set `CATALOG_SERVICE_URL` to a reachable Catalog server.
From `services/order-service`, load the trusted, Bash-compatible root `.env`.

```bash
set +x
set -a
source ../../.env
set +a
java -jar target/order-service-0.0.1-SNAPSHOT.jar
```

Check `http://localhost:8082/actuator/health` for the local Order instance.
The Docker gateway routes to the containerized Order instance by default.
