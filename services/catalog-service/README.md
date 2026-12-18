# Catalog Service

Catalog manages track metadata. The API is open for local development. Anyone
who knows a track ID can read that track, including drafts and archived tracks.

## Try it through the gateway

From the repository root, keep your existing `.env`. On a fresh checkout,
run `cp .env.example .env` and replace the example passwords. Then start
Docker Compose and create a draft.

```bash
docker compose up -d --build --wait
tracks=http://127.0.0.1:8090/api/v1/tracks
curl -i -H 'Content-Type: application/json' -d '{"title":"Night Session"}' "$tracks"
```

Copy the returned `id` into the next command. The example adds the remaining
metadata, publishes the track, then finds it in the published catalog.

```bash
id=REPLACE_WITH_THE_RETURNED_UUID
curl -i -X PUT "$tracks/$id" -H 'Content-Type: application/json' \
  -d '{"title":"Night Session","artist":"Mia Evans","genre":"Jazz","description":"Live recording","classification":"PREMIUM"}'
curl -i -X POST "$tracks/$id/publish"
curl -i "$tracks?q=night&genre=jazz&classification=PREMIUM"
```

## Endpoints

All paths below start with `/api/v1/tracks`. The gateway preserves the path and
query string when it calls Catalog on Docker port `8081`.

| Method | Path | Result |
| --- | --- | --- |
| POST | `/api/v1/tracks` | Create a `DRAFT` and return HTTP 201. |
| GET | `/api/v1/tracks/{id}` | Retrieve a track in any state. |
| PUT | `/api/v1/tracks/{id}` | Replace the metadata of a draft or published track. |
| POST | `/api/v1/tracks/{id}/publish` | Move a draft with an artist and genre to `PUBLISHED`. |
| POST | `/api/v1/tracks/{id}/unpublish` | Move a published track back to `DRAFT`. |
| POST | `/api/v1/tracks/{id}/archive` | Move a draft or published track to `ARCHIVED`. This is final. |
| GET | `/api/v1/tracks` | Return a JSON array of published tracks, newest first. |

Only send metadata in POST and PUT bodies. The server assigns the ID, creation
time and status. A title is required and can contain up to 200 characters.
Artist, genre and description are optional for drafts and have limits of 200,
100 and 2,000 characters respectively. Supplied text must be nonblank.
Classification accepts `FREE` or `PREMIUM`. **PUT replaces the full metadata.**
Omitted optional text fields are cleared and an omitted classification defaults
to `FREE`. A published track must keep its artist and genre.

Search accepts the following optional parameters. All filters apply together.

- `q` matches part of the title or artist, ignoring case. The characters `%`
  and `_` are treated literally.
- `artist`, `genre` and `classification` match the whole value, ignoring case.
- `page` starts at 0. `size` defaults to 20 and can range from 1 to 100.

Invalid input returns HTTP 400. An unknown ID returns 404. Invalid state
transitions, edits to archived tracks and concurrent write conflicts return 409.

## How the code fits together

1. `TrackController` converts HTTP requests into calls to the inbound ports
   `ManageTracksUseCase` and `QueryTracksUseCase`.
2. `TrackService` coordinates those calls. The plain Java domain types
   `Track` and `TrackMetadata` enforce the lifecycle and metadata rules.
3. `TrackRepository` is the outbound port. `JpaTrackRepositoryAdapter` maps
   tracks to JPA entities. Spring Data applies the published-only filter,
   sorting and pagination in the database.
4. Flyway migration V2 extends the original table. Existing tracks retain
   their IDs, titles, statuses and creation times, with a default classification
   of `FREE`. JPA uses the version column to detect overlapping writes.

## Test and run with Java 21

From the repository root, set `JAVA_HOME` to JDK 21 and run the Maven wrapper.

```bash
cd services/catalog-service
./mvnw clean verify
```

The integration tests use Spring MVC, Flyway, JPA and an isolated in-memory H2
database in PostgreSQL compatibility mode. They roll back after each test.
No running PostgreSQL or RabbitMQ instance is needed for the Maven tests.

To run the packaged application directly with the Dockerized PostgreSQL and
RabbitMQ dependencies, use the following from `services/catalog-service` with
a trusted, Bash-compatible root `.env`. The direct API uses port `8081`.
The Docker gateway continues to route to the Dockerized Catalog instance.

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
