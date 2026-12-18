# SoundHub API Gateway

The gateway listens on port `8080`. It uses Java 21, Spring Boot 3.5.16 and
Spring Cloud Gateway WebFlux from Spring Cloud 2025.0.3.

## Routes

Each route in [application.yml](src/main/resources/application.yml) matches the
listed path and its subpaths. The gateway forwards the original path and query
string. To change a destination, export its URL before starting the gateway,
for example `export CATALOG_SERVICE_URL=http://catalog-service:8081`.

| Path | Environment variable | Default URL |
| --- | --- | --- |
| `/api/v1/tracks` | `CATALOG_SERVICE_URL` | `http://localhost:8081` |
| `/api/v1/orders` | `ORDER_SERVICE_URL` | `http://localhost:8082` |
| `/api/v1/payments` | `PAYMENT_SERVICE_URL` | `http://localhost:8083` |
| `/api/v1/licenses` | `LICENSE_SERVICE_URL` | `http://localhost:8084` |
| `/api/v1/analytics` | `ANALYTICS_SERVICE_URL` | `http://localhost:8085` |

The [Catalog endpoints](../services/catalog-service/README.md#endpoints) handle
track metadata, publishing, archiving and search.
[`POST /api/v1/orders`](../services/order-service/README.md#try-it-through-docker-compose)
routes to Order, which checks the track directly with Catalog.
The other three paths are reserved for future endpoints.

## Run locally

Set `JAVA_HOME` to a JDK 21 installation. From the repository root, run
the tests and start the gateway. Tests use local HTTP stubs.

```bash
cd api-gateway
./mvnw verify
java -jar target/api-gateway-0.0.1-SNAPSHOT.jar
```

Start [Catalog Service](../services/catalog-service/README.md#test-and-run-with-java-21)
before creating a track. The Actuator health check covers the gateway itself
and works independently of Catalog.

```bash
base=http://localhost:8080
curl -fsS "$base/actuator/health"
curl -i -H 'Content-Type: application/json' \
  -d '{"title":"Night Session"}' "$base/api/v1/tracks"
```

Expect HTTP 200 with `{"status":"UP"}` and HTTP 201 with a new `DRAFT` track.
If another process uses IPv4 port 8080 and IPv6 loopback is free, append
`--server.address=::1` to the Java command and use `base='http://[::1]:8080'`.
