# Analytics Service

Consume events from other services to build reports on marketplace activity and sales.
This scaffold provides startup, infrastructure connections, and health endpoints.

## Project structure

- `src/main/java/com/soundhub/analytics/AnalyticsServiceApplication.java` starts the application.
- `src/main/resources/application.yml` holds runtime settings.
- `pom.xml` declares dependencies and packages the service as an executable JAR.
- `mvnw`, `mvnw.cmd`, and `.mvn/wrapper/` pin Maven for this service.

`@SpringBootApplication` marks the entry point. It lets Spring find components in
this package and its subpackages and use auto-configuration. Auto-configuration
uses the dependencies and settings to set up things like the web server, database
connection pool, and RabbitMQ client.

## Dependencies

| Dependency | Purpose |
| --- | --- |
| Spring Web | Runs the HTTP server. |
| Spring Data JPA and PostgreSQL Driver | Provide persistence support and connect to PostgreSQL. |
| Spring AMQP | Connects to RabbitMQ for future messaging. |
| Flyway Core and PostgreSQL module | Apply and track versioned database changes. |
| Spring Boot Actuator | Provides health, info, and metrics endpoints. |
| Bean Validation | Supports input constraints when request models are added. |
| Spring Boot Test | Provides test tools, including JUnit. |

## Configuration

The application listens on port `8085`. Spring reads placeholders such as
`${ANALYTICS_DB_PASSWORD}` from the environment. A colon in a placeholder
introduces a fallback value.

- `ANALYTICS_DB_PASSWORD` comes from the repository’s root `.env`.
  `ANALYTICS_DB_URL` and `ANALYTICS_DB_USER` default to
  `jdbc:postgresql://localhost:5432/analytics_db` and `analytics_user`.
- HikariCP reuses up to five database connections. Flyway is enabled and will look
  for migrations on the classpath under `db/migration`. Hibernate’s `validate`
  mode checks mappings against the schema. With Open Session in View disabled,
  future request handlers should fetch the data they need inside a transaction.
- RabbitMQ uses the root `.env` settings `RABBITMQ_DEFAULT_USER`,
  `RABBITMQ_DEFAULT_PASS`, and `RABBITMQ_DEFAULT_VHOST`. You can override them
  with `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, and `RABBITMQ_VHOST`.
  The host, port, and virtual host default to `localhost`, `5672`, and `soundhub`.

## Build, test, and run

From the repository root, use Bash with `JAVA_HOME` pointing to a JDK 21
installation.

```bash
cd services/analytics-service
./mvnw test
./mvnw verify
```

`test` runs the available automated tests. `verify` also packages the executable
JAR. To start it, make sure PostgreSQL and RabbitMQ are reachable from your machine,
then load the project’s trusted, Bash-compatible `.env` from the service directory.

```bash
set +x
set -a
source ../../.env
set +a
java -jar target/analytics-service-0.0.1-SNAPSHOT.jar
```

From another terminal:

```bash
curl -fsS http://localhost:8085/actuator/health
```

A healthy service returns HTTP 200 with `{"status":"UP"}`. The health check
includes PostgreSQL and RabbitMQ and hides component details. You can also query
`/actuator/info` and `/actuator/metrics` on the same port.
