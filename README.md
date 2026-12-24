# Workshop Manager - incremental migration

Run the same Angular client against a gateway, a customer service and an isolated copy of the remaining monolith. This demo uses its own data. It can run alongside the original application on port 4200.

## Start the demo

Place the [frontend](https://github.com/DumitruPirontea/workshop-manager-frontend), [monolith](https://github.com/DumitruPirontea/workshop-manager-monolith) and this repository in the same directory using the default repository names. Start Docker and run this command from workshop-manager-microservices.

```sh
docker compose up --build --wait
```

Open [the distributed demo](http://127.0.0.1:4217) and select Admin or Mechanic. Demo credentials are public. Keep this stack local. Run `docker compose down` from this repository to stop it without deleting the data.

| Component | Address | Responsibility |
| --- | --- | --- |
| Angular and Nginx | localhost:4217 | Serve the original frontend and proxy API calls |
| Spring Cloud Gateway | localhost:8081 | Route customer requests to customer-service and remaining API calls to legacy |
| customer-service | internal port 8082 | Customer CRUD, search, validation and authorization |
| customer-db | localhost:15432 | PostgreSQL 18, database and user `customers`, local password `customers_demo` |
| legacy | internal port 8080 | Login, vehicles, orders, stock and dashboard |
| legacy-db | internal port 5432 | Separate PostgreSQL volume for legacy data |

## Where the boundary is today

The customer service owns its schema through Flyway. Hibernate only validates it. The two initial demo owners match the vehicle owners seeded by the isolated legacy instance. Keep the two volumes together when backing up or restoring the demo. This is a fresh demo, not an importer for an existing database.

The service verifies bearer tokens with the issuer through `GET /api/auth/me`. Both roles can read customer records. Only admins can change them.

The legacy vehicle foreign key still requires an owner ID. On creation, the service reserves one through the legacy API using a generic placeholder. New contact details and edits stay in customer-db. The placeholder also keeps the dashboard count current. A failed local insert triggers a best-effort release of the reserved ID. When deleting a customer, the service flushes its local change and requests removal of the reference. An existing vehicle causes a 409 and rolls back the local delete.

These are two local transactions. A lost response or process failure between commits can leave an unmatched reference. The adapter is temporary until vehicle ownership and dashboard counts move out of the legacy application. Do not mix this stack with the original database or write directly to the legacy customer endpoint.

## Verify

Use JDK 25 and Docker. Open the root pom.xml in IntelliJ. Maven tests use HTTP stubs and a disposable PostgreSQL container. The PowerShell check requires the running distributed demo and creates and removes its own customer and vehicle. Run it without concurrent edits to customer counts.

```powershell
.\mvnw.cmd verify
.\scripts\check-customers.ps1
```

For Angular development, set `$env:API_TARGET = "http://127.0.0.1:8081"` and run `npm start -- --port 4218` from the frontend repository after npm ci.
