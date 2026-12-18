# SoundHub

A cloud-native music streaming and digital licensing marketplace.

## Overview

SoundHub is a cloud-native music marketplace designed to connect independent artists with listeners and commercial music buyers.

The platform combines music streaming, digital licensing and distributed transaction management through an event-driven microservices architecture.

The project explores the design and implementation of reliable, scalable and maintainable distributed systems using modern software engineering and cloud-native practices.

## Run the backend locally

Install Docker with Docker Compose. Docker builds and tests each application
with Maven and Java 21, then runs its JAR in a smaller Java 21 runtime image.

1. From the repository root, keep your existing `.env`. On a fresh checkout,
   run `cp .env.example .env` and replace the example passwords.
2. Start the backend and wait for the health checks to pass.

```bash
docker compose up -d --build --wait
docker compose ps
```

Expect eight healthy containers. Compose starts PostgreSQL and RabbitMQ first,
then the five services, then the API Gateway. The first build downloads the
Java images and Maven dependencies. Run the same command after source changes.

### Check the gateway and create a track

The gateway is available at `http://127.0.0.1:8090`. Docker maps host port
`8090` to container port `8080` so another project can keep using host port
`8080`. To change the host port, set `GATEWAY_PORT` in `.env`, run
`docker compose up -d --wait`, and adjust the URL below.

```bash
base=http://127.0.0.1:8090
curl -fsS "$base/actuator/health"
curl -i -H 'Content-Type: application/json' \
  -d '{"title":"Night Session"}' "$base/api/v1/tracks"
```

The gateway should report `{"status":"UP"}`. Each successful POST returns
HTTP 201 and saves one new `DRAFT` track in `catalog_db`.

### How the containers connect

The gateway forwards the original request path and query string. The five
services are reachable by name on the Compose network. Only the gateway
publishes an application port on the host.

| API prefix | Docker destination | PostgreSQL database |
| --- | --- | --- |
| `/api/v1/tracks` | `catalog-service:8081` | `catalog_db` |
| `/api/v1/orders` | `order-service:8082` | `order_db` |
| `/api/v1/payments` | `payment-service:8083` | `payment_db` |
| `/api/v1/licenses` | `license-service:8084` | `license_db` |
| `/api/v1/analytics` | `analytics-service:8085` | `analytics_db` |

The [Catalog API](services/catalog-service/README.md#endpoints) supports track
metadata, publishing, archiving and published-track search. The remaining
four prefixes are reserved for future endpoints. Each application provides
its own `/actuator/health` check.

Services use `postgres:5432` and `rabbitmq:5672` inside Docker. Host tools can
reach PostgreSQL at `127.0.0.1:5433`, RabbitMQ at `127.0.0.1:5672`, and the
[RabbitMQ management UI](http://127.0.0.1:15672) with the credentials in `.env`.

### Data and troubleshooting

PostgreSQL runs the [database setup script](infrastructure/postgres/01-create-databases.sql)
only on an empty volume. Existing volumes keep their databases, users and
passwords. Keep `.env` in sync with those credentials. Editing the file alone
doesn't change passwords in an initialized database or broker.

Use `docker compose logs --tail=100 catalog-service` to inspect startup errors.
To check a service directly from the gateway container, run
`docker compose exec api-gateway wget -qO- http://catalog-service:8081/actuator/health`.
Use `docker compose stop` to stop the backend. The named volumes
`soundhub_postgres_data` and `soundhub_rabbitmq_data` retain the data.
Avoid `docker compose down -v` because it deletes those volumes.

## Features

- Music discovery, streaming and playlist management.

- Artist profiles and music publishing.

- Personal and commercial music licensing.

- Limited and exclusive license reservations.

- Distributed purchase and payment workflows.

- Digital license issuance and activation.

- Artist revenue and sales analytics.

- Event-driven notifications.
