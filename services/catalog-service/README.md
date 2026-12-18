# Catalog Service

Catalog will manage SoundHub's music metadata. Its first use case creates a draft
track through `POST /api/v1/tracks`.

**This endpoint is temporary and intended for local development. It is
unauthenticated. Secure it before production use.**

## Hexagonal Architecture in this service

The domain owns business rules. The application coordinates what happens during
a use case. Ports are Java interfaces that define how the application is called
and what it needs from the outside. Adapters connect those interfaces to real
technologies, such as HTTP and PostgreSQL.

```text
com.soundhub.catalog
├── domain
│   ├── model
│   └── exception
├── application
│   ├── port
│   │   ├── in
│   │   └── out
│   └── service
└── infrastructure
    ├── adapter
    │   ├── in/web
    │   └── out/persistence
    └── config
```

Source code dependencies point inward. Infrastructure imports application ports
and domain types. Application code uses its ports and domain types. The domain
uses only the Java standard library. At runtime the application calls the
persistence adapter through the outbound port, which is owned by the application.
That interface lets a unit test swap PostgreSQL for a fake repository.

## What each class does

| Class | Responsibility |
| --- | --- |
| `Track` | Owns the track data and title rules. The draft factory assigns a UUID, creation time, and `DRAFT` status. |
| `TrackStatus` | Defines the track's supported status, currently `DRAFT`. |
| `InvalidTrackTitleException` | Signals that a title failed a domain rule. |
| `CreateTrackUseCase` | Inbound port that exposes draft track creation. |
| `TrackRepository` | Outbound port that describes the save operation the use case needs. |
| `CreateTrackService` | Creates a draft through the domain factory, saves it through the outbound port, and returns it. |
| `TrackController` | Accepts the POST and turns the result into HTTP `201` or title errors into HTTP `400`. |
| `CreateTrackRequest` | Reads the JSON title as text so numeric and boolean values cannot become titles. |
| `TrackResponse` | Copies the track fields into the HTTP response body. |
| `TrackJpaEntity` | Describes how JPA stores the fields in the `tracks` table. |
| `SpringDataTrackRepository` | Extends `JpaRepository` so Spring Data supplies the database operations. |
| `JpaTrackRepositoryAdapter` | Implements the outbound port by mapping a domain track to a JPA entity and saving it. |
| `TrackConfiguration` | Registers the plain Java application service as a Spring bean and supplies its repository. |
| `TrackTest` | Tests the draft factory and title rules with JUnit. |
| `CreateTrackServiceTest` | Checks the use case with an in-memory fake repository. |
| `TrackControllerTest` | Exercises JSON input and HTTP responses using Spring MVC and a mocked outbound port. |

## From HTTP to PostgreSQL

1. Spring MVC reads the JSON request into `CreateTrackRequest` and routes it to `TrackController`.
2. The controller passes the title to `CreateTrackUseCase`. Its implementation asks `Track` to validate the title and create a draft. Titles must contain text and may have up to 200 characters.
3. The service calls `TrackRepository.save`. The JPA adapter copies the fields into `TrackJpaEntity`, and Spring Data writes the row to PostgreSQL.
4. After the save succeeds, the controller maps the draft to `TrackResponse` and sends HTTP `201 Created`. An invalid title produces HTTP `400 Bad Request` before any save.

Spring supplies dependencies through constructors. The controller receives a
`CreateTrackUseCase`. The `@Bean` method in `TrackConfiguration` constructs
`CreateTrackService` with the `TrackRepository` implementation. The
`@Repository` adapter receives the Spring Data repository that Spring creates.
The domain and application classes can be constructed directly in tests.

Flyway runs `src/main/resources/db/migration/V1__create_tracks_table.sql` on
startup to create the table. Hibernate's `ddl-auto: validate` checks that the
entity mapping matches the database schema.

## Build, test, and run

With JDK 21 selected, run from the repository root.

```bash
cd services/catalog-service
./mvnw test
./mvnw verify
```

These tests use a fake or mocked repository where needed and can run without
PostgreSQL or RabbitMQ. To run the packaged service on port `8081`, make sure
the existing Compose dependencies are reachable, then load the repository's
trusted, Bash-compatible `.env` from the Catalog service directory.

```bash
set +x
set -a
source ../../.env
set +a
export RABBITMQ_USER="$RABBITMQ_DEFAULT_USER"
export RABBITMQ_PASSWORD="$RABBITMQ_DEFAULT_PASS"
export RABBITMQ_VHOST="${RABBITMQ_DEFAULT_VHOST:-soundhub}"
java -jar target/catalog-service-0.0.1-SNAPSHOT.jar
```

From another terminal, check health and try creating a draft. The final request
shows the error response for a blank title.

```bash
curl -fsS http://localhost:8081/actuator/health
curl -i -H 'Content-Type: application/json' \
  -d '{"title":"Night Session"}' http://localhost:8081/api/v1/tracks
curl -i -H 'Content-Type: application/json' \
  -d '{"title":"   "}' http://localhost:8081/api/v1/tracks
```
