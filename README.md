# Workshop Manager - microservices

Run the same Angular client as the [standalone monolith](https://github.com/DumitruPirontea/workshop-manager-monolith) against four independent Spring Boot services. The demos can run side by side and keep separate data.

## Start the demo

Clone the [frontend](https://github.com/DumitruPirontea/workshop-manager-frontend) and this repository into sibling folders using their default names. Start Docker and run this command from `workshop-manager-microservices`.

```sh
docker compose up --build --wait
```

Open [the distributed demo](http://127.0.0.1:4217) and select Admin or Mechanic. Enter `admin` / `admin123` or `mechanic` / `mechanic123` on the Keycloak page. Demo credentials are public. Keep this stack local. Run `docker compose down` from this repository to stop it without deleting the data.

| Component | Address | Responsibility |
| --- | --- | --- |
| Angular and Nginx | localhost:4217 | Serve the original frontend and proxy API calls |
| Spring Cloud Gateway | localhost:8081 | Route the five public API resources and validate access tokens |
| customer-service | internal port 8082 | Customers, vehicles and ownership |
| inventory-service | internal port 8083 | Parts, stock and reservations |
| work-order-service | internal port 8084 | Repairs, order transitions and line items |
| dashboard-service | internal port 8085 | Combine live summaries from the three data services |
| Keycloak | localhost:8180 | Login, logout, roles and token issuance |

Each data service runs Flyway against its own PostgreSQL 18 instance. To inspect the demo with DBeaver, connect to 127.0.0.1 using the matching port.

| Service | Port | Database and user | Local password |
| --- | --- | --- | --- |
| Customers | 15432 | customers | customers_demo |
| Inventory | 15433 | inventory | inventory_demo |
| Work orders | 15434 | orders | orders_demo |

**Upgrading from the shared database demo**. Stop the old stack with `docker compose down` before switching versions. The new volumes start with sample records. Compose does not import data from previous volumes. Preserve all three new volumes together when backing up the demo.

## Explore the API

Open [Swagger UI](http://localhost:8081/docs.html) or import the [OpenAPI contract](api-gateway/src/main/resources/static/openapi.yaml) into Bruno. For a local import set the server to `http://localhost:8081`. The gateway serves the documentation publicly and requires a Keycloak token for all business operations.

Sign in to the demo and open the browser's Network panel. Reload the dashboard and select the request to `/api/dashboard`. Copy only the token after `Bearer` from the Authorization request header into **Authorize** in the local Swagger UI. Keep the token private. Try `GET /api/parts?lowStock=true` first. Writes change real demo data. Clear the authorization when done.

The specification is maintained by hand. Update it when changing a public controller or gateway route.

## Identity

Compose mounts `keycloak/auth.json` into the Angular image. The browser uses Keycloak's authorization code flow with PKCE (S256). The public client has no secret and password grants are disabled. The gateway and all four services each verify JWTs using the workshop realm's signing keys, issuer, workshop-api audience and workshop_roles claim. Customer requests no longer require a separate identity lookup. The standalone monolith keeps its own sign-in flow.

Keycloak runs in development mode with a disposable database. Realm settings and demo users come from `keycloak/workshop-realm.json`. Changes inside the running identity server disappear on container recreation. Sign in again after recreating it. Business data uses separate persistent volumes.

## Follow a repair

1. The gateway routes `/api/customers` and `/api/vehicles` to customer-service. A local foreign key protects ownership. When a repair starts, work-order-service marks the vehicle as having history before saving the order. This prevents a concurrent delete. A failed order insert can leave that flag set.
2. When a mechanic adds a part, work-order-service sends a stock command to inventory-service with the order ID and revision. Inventory checks availability, reserves units and returns the price. It stores the latest receipt per order so a retry of the same revision can return the original result without moving stock twice.
3. Cancelling releases the reservation. Completing consumes it. Repeating the close returns HTTP 409.
4. The dashboard requests three summaries over HTTP with the user's bearer token. Counts and revenue may reflect slightly different instants. The gateway exposes no internal endpoints.

Each service commits locally. A network failure triggers one retry of the stock command. If inventory commits and the order transaction fails, repeat the same operation before making another change. Persistent inconsistencies require manual reconciliation. This demo has no distributed transaction or background recovery worker.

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
