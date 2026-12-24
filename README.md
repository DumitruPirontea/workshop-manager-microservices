# Workshop Manager - incremental migration

Spring Cloud Gateway MVC listens on port 8081. Angular keeps the same API as the [monolith](https://github.com/DumitruPirontea/workshop-manager-monolith).

| Route | Destination |
| --- | --- |
| `/api/customers` and customer details | customer-service on 8082 |
| Other `/api/**` requests | monolith on 8080 |

The customer service checks each bearer token through the monolith's `GET /api/auth/me` endpoint. Admins can manage customers and mechanics can read them. The service runs separately but still shares the customers table so vehicle foreign keys and dashboard counts remain consistent. The monolith owns Flyway migrations. The customer service validates the schema on startup.

## Run locally

Use JDK 25 and Docker. Run `.\mvnw.cmd verify` to test with a temporary PostgreSQL 18 container and HTTP stubs. The tests do not require the live monolith.

Start the monolith and its database first. Open the root pom.xml in IntelliJ and run CustomerApplication and GatewayApplication, or run these commands in separate PowerShell terminals from this directory.

```powershell
.\mvnw.cmd -pl customer-service spring-boot:run
```

```powershell
.\mvnw.cmd -pl api-gateway spring-boot:run
```

Check [customer health](http://127.0.0.1:8082/actuator/health) and [gateway health](http://127.0.0.1:8081/actuator/health). For custom ports set MONOLITH_URL on both applications and CUSTOMER_SERVICE_URL on the gateway. The customer service reads DB_PORT, DB_NAME, DB_USER and DB_PASSWORD from its environment and defaults to the local demo settings.

To try the [Angular client](https://github.com/DumitruPirontea/workshop-manager-frontend) alongside the Docker demo, run these commands from the frontend folder after npm ci.

```powershell
$env:API_TARGET = "http://127.0.0.1:8081"
npm start -- --port 4217
```

Open [the client](http://localhost:4217), sign in and open Customers. Both clients use the same live data. The original Docker demo on port 4200 still connects directly to the monolith.
