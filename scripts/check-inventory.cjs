const assert = require("node:assert/strict");
const { randomUUID } = require("node:crypto");

module.exports = async function checkInventory(
  request,
  base,
  headers,
  repairDemo,
) {
  async function send(method, path, status, data) {
    const response = await request.fetch(base + "api/" + path, {
      method,
      headers,
      data,
    });
    assert.equal(
      response.status(),
      status,
      method + " " + path + " returned " + response.status(),
    );
    if (status !== 204 && status < 400) return response.json();
  }

  const part = await send("POST", "parts", 201, {
    name: "Smoke test",
    reference: "TEST-" + randomUUID(),
    stockQuantity: 0,
    minimumStock: 1,
    unitPrice: 12.5,
  });
  const path = "parts/" + part.id;
  const stock = async (onHand, reserved) => {
    const item = await send("GET", path, 200);
    assert.deepEqual(
      [item.stockQuantity, item.reservedQuantity, item.availableQuantity],
      [onHand, reserved, onHand - reserved],
    );
  };
  if (!repairDemo) {
    try {
      await send("PATCH", path + "/stock", 200, { quantity: 3 });
      await stock(3, 0);
    } finally {
      await send("DELETE", path, 204);
    }
    return;
  }

  // This scenario creates permanent repair history. Only use a disposable demo.
  await send("PATCH", path + "/stock", 200, { quantity: 1 });
  const before = await send("GET", "dashboard", 200);
  const vehicleId = (await send("GET", "vehicles?size=1", 200)).content[0].id;
  const create = () =>
    send("POST", "work-orders", 201, {
      vehicleId,
      description: "Inventory integration test",
      laborCost: 10,
    });
  const orders = await Promise.all([create(), create()]);
  await send("DELETE", "vehicles/" + vehicleId, 409);
  const paths = orders.map((o) => "work-orders/" + o.id);
  const line = { partId: part.id, quantity: 1 };
  const results = await Promise.all(
    paths.map((order) =>
      request.post(base + "api/" + order + "/parts", { headers, data: line }),
    ),
  );
  const statuses = results.map((r) => r.status());
  assert.deepEqual([...statuses].sort(), [200, 409]);
  const first = paths[statuses.indexOf(200)],
    second = paths[statuses.indexOf(409)];
  await stock(1, 1);
  await send("DELETE", path, 409);
  await send("PATCH", first + "/status", 200, { status: "CANCELLED" });
  await stock(1, 0);
  await send("POST", second + "/parts", 200, line);
  await send("PATCH", path + "/stock", 200, { quantity: 2 });
  await stock(3, 1);
  await send("PATCH", second + "/status", 200, { status: "IN_PROGRESS" });
  await send("PATCH", second + "/status", 200, { status: "COMPLETED" });
  await send("PATCH", second + "/status", 409, { status: "COMPLETED" });
  await stock(2, 0);
  const after = await send("GET", "dashboard", 200);
  assert.equal(after.completedOrders, before.completedOrders + 1);
  assert.equal(Math.round((after.revenue - before.revenue) * 100), 2250);
  console.log(
    "Concurrent reservations, cancellation, restock and single consumption OK",
  );
};
