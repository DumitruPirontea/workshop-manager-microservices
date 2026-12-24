# Workshop Manager - incremental migration

The Spring Cloud Gateway MVC application forwards /api/** to the [monolith](https://github.com/DumitruPirontea/workshop-manager-monolith). The monolith still owns authentication, business rules and storage. The gateway has no database. As each service moves out, its routes can move with it while Angular keeps the same API.

## Run locally

Start the monolith on port 8080. Open the root pom.xml in IntelliJ with JDK 25 and run GatewayApplication, or use PowerShell from this directory.

```powershell
.\mvnw.cmd verify
.\mvnw.cmd -pl api-gateway spring-boot:run
```

The tests use a temporary HTTP server and run independently of the monolith. Check [gateway health](http://127.0.0.1:8081/actuator/health) after startup. Set MONOLITH_URL before starting the gateway to change the upstream address.

To try the [Angular client](https://github.com/DumitruPirontea/workshop-manager-frontend) alongside the Docker demo, run these commands from the frontend folder after npm ci.

```powershell
$env:API_TARGET = "http://127.0.0.1:8081"
npm start -- --port 4217
```

Open [the client](http://localhost:4217), sign in and open Customers. Both clients use the same live data. The original Docker demo on port 4200 still connects directly to the monolith.
