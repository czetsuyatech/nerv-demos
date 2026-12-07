# NERV Audit 2.1.0 user-profile demo

The demo records changes to an Envers `@Audited` user profile. Vertical mode records individual field changes. Horizontal mode returns entity snapshots by revision.

## Start in vertical mode

Use Java 21+, Maven 3.9+, and PostgreSQL. For an isolated PostgreSQL instance, start this container with an unused local port 5432:

```bash
docker run -d --rm --name nerv-audit-postgres -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=nerv_examples -e POSTGRES_USER=nerv -e POSTGRES_PASSWORD=nerv \
  postgres:17.6
docker exec nerv-audit-postgres pg_isready -U nerv -d nerv_examples
docker exec nerv-audit-postgres psql -U nerv -d nerv_examples -c 'CREATE SCHEMA IF NOT EXISTS nervaudit;'
```

Run the application from this module when PostgreSQL is ready:

```bash
mvn spring-boot:run
```

Liquibase initializes the application, Envers revision, and vertical audit tables in the empty `nervaudit` schema. The application listens on port 8080.

## Record and inspect a change

```bash
curl -fsS http://localhost:8080/users \
  -H 'Content-Type: application/json' \
  -d '{"username":"sam","firstName":"Sam","lastName":"Rivera"}'
```

Set `USER_ID` to the `id` returned in the response.

```bash
curl -fsS -X PUT "http://localhost:8080/users/$USER_ID" \
  -H 'Content-Type: application/json' \
  -d '{"username":"sam","firstName":"Samantha","lastName":"Rivera"}'

curl -fsS -G \
  http://localhost:8080/management/nerv-audit/audits/vertical/com.czetsuyatech.nerv.audit.persistence.entity.UserEntity \
  --data-urlencode "id=$USER_ID" \
  --data-urlencode 'oldValue=Sam' \
  --data-urlencode 'newValue=Samantha'
```

The result's `content` shows the changed field, its old and new values, and the revision metadata. Use zero-based `page` and `size` to browse additional rows. `GET /users/{id}` reads current state and `DELETE /users/{id}` exercises deletion.

## Try horizontal revisions

Start with another empty database containing an empty `nervaudit` schema. Point `SPRING_DATASOURCE_URL` at it and start the module with:

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--nerv.audit.audit-strategy-type=horizontal
```

Repeat the create and update steps, then request the revision history:

```bash
curl -fsS 'http://localhost:8080/management/nerv-audit/audits/horizontal/UserEntity?size=20'
```

The response includes a snapshot and revision metadata for each revision. Horizontal history uses the simple entity name. Vertical entity search uses the fully qualified name.

## Adapt and test

- Depend on `com.czetsuyatech.nerv:nerv-audit-spring-boot-starter:2.1.0`, then annotate entities you want audited. Use `UserEntity` and `UserServiceImpl` to see how an audited entity changes inside a transaction.
- Select an audit strategy with `nerv.audit.audit-strategy-type` and install its matching DDL. This module picks a strategy-specific Liquibase changelog. Its scripts target fresh schemas.
- Use `AuditOperations.search(entity, query)` for vertical access and `AuditOperations.history(entity, query)` for horizontal access. Enable `nerv.audit.operations.web.enabled` to use the management endpoints shown here. Give audit history the same access controls as the underlying user data when adapting the demo.
- Run `mvn test` in this module for H2-backed snapshot and HTTP coverage. Run `mvn -Pintegration-tests verify` with Docker for PostgreSQL vertical migration, writes, and query coverage.

Stop the demo container with `docker stop nerv-audit-postgres` when finished.
