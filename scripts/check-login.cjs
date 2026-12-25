const { chromium } = require("playwright-core");
const checkInventory = require("./check-inventory.cjs");
const assert = require("node:assert/strict");
const { execFileSync } = require("node:child_process");

async function checkDocs(browser, bearer) {
  const docs = await browser.newPage();
  docs.setDefaultTimeout(10000);
  try {
    await docs.goto("http://127.0.0.1:8081/docs.html");
    await docs.locator(".opblock").first().waitFor();
    assert.equal(await docs.locator(".opblock").count(), 24);
    assert.equal(await docs.locator(".errors-wrapper").count(), 0);
    await docs.locator(".auth-wrapper button.authorize").click();
    const modal = docs.locator(".dialog-ux");
    await modal.locator("input").fill(bearer.slice("Bearer ".length));
    await modal.locator("button.authorize").click();
    await modal.locator("button.btn-done").click();
    const operation = docs.locator("#operations-dashboard-getDashboard");
    await operation.locator(".opblock-summary-control").click();
    await operation.locator(".try-out__btn").click();
    const dashboard = docs.waitForResponse(
      (r) => r.url() === "http://127.0.0.1:8081/api/dashboard",
    );
    await operation.locator("button.execute").click();
    assert.equal((await dashboard).status(), 200);
    console.log("Swagger UI and authenticated dashboard OK");
  } finally {
    await docs.close();
  }
}

(async () => {
  const browser = await chromium.launch({ channel: "chrome", headless: true });
  try {
    const p = await browser.newPage();
    p.setDefaultTimeout(12000);
    const base = "http://127.0.0.1:4217/";
    const click = (name) =>
      p.getByRole("button", { name, exact: true }).click();
    p.on("response", (r) => {
      if (!r.ok() && r.status() >= 400)
        console.log(r.status(), new URL(r.url()).pathname);
    });
    await p.goto(base);
    assert.equal((await p.request.get(base + "api/customers")).status(), 401);
    for (const role of ["Admin", "Mechanic"]) {
      const username = role.toLowerCase();
      await click(role);
      await p.locator("#password").waitFor();
      const login = new URL(p.url());
      assert.equal(login.origin, "http://localhost:8180");
      assert.equal(login.searchParams.get("code_challenge_method"), "S256");
      assert.equal(login.searchParams.get("response_type"), "code");
      await p.locator("#username").fill(username);
      await p.locator("#password").fill(username + "123");
      const dashboard = p.waitForResponse(
        (r) => r.url() === base + "api/dashboard",
      );
      await p.locator("#kc-login").click();
      const response = await dashboard;
      assert.equal(response.status(), 200);
      const bearer = await response.request().headerValue("authorization");
      assert.ok(bearer?.startsWith("Bearer "));
      const headers = { Authorization: bearer };
      await p.locator(".metric.dark").waitFor();
      await Promise.all([
        p.waitForResponse((r) => r.url().includes("/api/customers") && r.ok()),
        click("Customers"),
      ]);
      await Promise.all([
        p.waitForResponse((r) => r.url().includes("/api/vehicles") && r.ok()),
        click("Vehicles"),
      ]);
      await Promise.all([
        p.waitForResponse((r) => r.url().includes("/api/parts") && r.ok()),
        click("Inventory"),
      ]);
      await Promise.all([
        p.waitForResponse((r) => r.url().includes("/api/work-orders") && r.ok()),
        click("Work orders"),
      ]);
      if (role === "Admin") {
        await checkDocs(browser, bearer);
        await checkInventory(
          p.request,
          base,
          headers,
          process.argv.includes("--repair-demo"),
        );
        execFileSync(
          "pwsh",
          ["-NoProfile", "-File", __dirname + "/check-customers.ps1"],
          {
            stdio: "inherit",
            env: { ...process.env, WORKSHOP_AUTHORIZATION: bearer },
          },
        );
      } else {
        for (const path of ["customers", "vehicles", "parts"]) {
          const result = await p.request.post(base + "api/" + path, {
            headers,
            data: {},
          });
          assert.equal(result.status(), 403);
        }
      }
      await click("Sign out");
      await p.getByText("Sign in with Keycloak").waitFor();
      console.log(role, "OK");
    }
  } finally {
    await browser.close();
  }
})().catch((err) => {
  console.error(err.message.split("Call log:")[0]);
  process.exitCode = 1;
});
