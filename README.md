# Workshop Manager - incremental migration

Run the same Angular client against a gateway, three services and an isolated copy of the remaining monolith. This demo uses its own data. It can run alongside the original application on port 4200.

## Start the demo

Place the [frontend](https://github.com/DumitruPirontea/workshop-manager-frontend), [monolith](https://github.com/DumitruPirontea/workshop-manager-monolith) and this repository in the same directory using the default repository names. Start Docker and run this command from workshop-manager-microservices.

```sh
docker compose up --build --wait
```

Open [the distributed demo](http://127.0.0.1:4217) and select Admin or Mechanic. Enter `admin` / `admin123` or `mechanic` / `mechanic123` on the Keycloak page. Demo credentials are public. Keep this stack local. Run `docker compose down` from this repository to stop it without deleting the data.

| Component | Address | Responsibility |
| --- | --- | --- |
| Angular and Nginx | localhost:4217 | Serve the original frontend and proxy API calls |
| Spring Cloud Gateway | localhost:8081 | Route customers, parts and orders to their services and remaining API calls to legacy |
| customer-service | internal port 8082 | Customer CRUD, search, validation and authorization |
| inventory-service | internal port 8083 | Parts catalog, availability, low stock and restocking |
| work-order-service | internal port 8084 | Repair history, line items, stock reservations and order transitions |
| customer-db | localhost:15432 | PostgreSQL 18, database and user `customers`, local password `customers_demo` |
| Keycloak | localhost:8180 | Login, logout, roles and token issuance |
| legacy | internal port 8080 | Vehicles, owner references and dashboard |
| legacy-db | internal port 5432 | Vehicles, work orders and shared stock |

## Identity

Compose mounts `keycloak/auth.json` into the Angular image. The browser uses Keycloak's authorization code flow with PKCE (S256). The public client has no secret and password grants are disabled. The gateway, all three services and the isolated legacy API each verify JWTs using the workshop realm's signing keys, issuer, workshop-api audience and workshop_roles claim. Customer requests no longer require a separate identity lookup. The standalone monolith keeps its own sign-in flow.

Keycloak runs in development mode with a disposable database. Realm settings and demo users come from `keycloak/workshop-realm.json`. Changes inside the running identity server disappear on container recreation. Sign in again after recreating it. Business data uses separate persistent volumes.

## Inventory and work orders

The gateway forwards `/api/parts` and its subpaths to inventory-service. Mechanics can read the catalog. Only admins can edit it or receive stock. Both roles can use `/api/work-orders` and its subpaths, including `/api/work-orders/{id}/parts`. The gateway sends these requests to work-order-service.

Both services use the same parts table during this step of the migration. Legacy runs Flyway migrations. The order service updates reservations, line items and order status in one PostgreSQL transaction. The reservation query checks availability and captures the price in the same statement. Closing a repair locks the order and processes parts by ID. A repeated close returns 409 and leaves stock and revenue unchanged. Inventory locks the part row before receiving stock or changing a price. It cannot update the reservation column. On startup, the one-shot inventory-access container configures separate database roles for inventory and orders, then exits. The repairs role can read vehicle IDs and part prices but cannot change either.

## Customers and vehicles

The customer service owns its schema through Flyway. Hibernate only validates it. The two initial demo owners match the vehicle owners seeded by the isolated legacy instance. Keep the two volumes together when backing up or restoring the demo. This is a fresh demo, not an importer for an existing database.

Both roles can read customer records. Only admins can change them.

The legacy vehicle foreign key still requires an owner ID. On creation, the service reserves one through the legacy API using a generic placeholder. New contact details and edits stay in customer-db. The placeholder also keeps the dashboard count current. A failed local insert triggers a best-effort release of the reserved ID. When deleting a customer, the service flushes its local change and requests removal of the reference. An existing vehicle causes a 409 and rolls back the local delete.

These are two local transactions. A lost response or process failure between commits can leave an unmatched reference. The adapter is temporary until vehicle ownership and dashboard counts move out of the legacy application. Do not mix this stack with the original database or write directly to the legacy customer endpoint.

## Verify

Use JDK 25 and Docker. Open the root pom.xml in IntelliJ. Maven tests use HTTP stubs and a disposable PostgreSQL container.

```powershell
.\mvnw.cmd verify
```

With Node, Chrome and PowerShell 7 installed, run the browser check against the running demo. It signs in and out with both roles, checks access restrictions and creates and removes a customer and vehicle. Avoid concurrent changes to customer counts.

```powershell
npm ci --prefix scripts
node scripts/check-login.cjs
```

The browser check also receives stock and removes its temporary part. To race two orders for one unit, run `node scripts/check-login.cjs --repair-demo` **only on a disposable demo**. This option leaves two orders and their part in the repair history. It verifies cancellation, restocking with an active reservation and rejection of duplicate completion. It checks that revenue increases exactly once.
