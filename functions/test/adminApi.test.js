"use strict";

const { after, before, test } = require("node:test");
const assert = require("node:assert/strict");
const { fakeIdToken } = require("./helpers");

const app = require("../index");
const { resolveCategory } = require("../admin/categories");
const { loadPricing } = require("../pricing");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");

const db = getFirestore();
const run = Date.now();
const adminUid = `api-admin-${run}`;
const customerUid = `api-customer-${run}`;
const otherUid = `api-other-${run}`;
const admin = fakeIdToken(adminUid, { admin: true });
const customer = fakeIdToken(customerUid);
const other = fakeIdToken(otherUid);

// Test files share one emulator, so every name here is unique to this run.
const CATEGORY = `Api ${run}`;
const path = (name) => `/admin/categories/${encodeURIComponent(name)}`;

let server;
let baseUrl;

before(async () => {
  for (const uid of [adminUid, customerUid, otherUid]) {
    await getAuth().createUser({ uid, email: `${uid}@example.com`, emailVerified: true });
  }
  server = app.listen(0, "127.0.0.1");
  await new Promise((resolve) => server.once("listening", resolve));
  baseUrl = `http://127.0.0.1:${server.address().port}`;
  assert.equal((await call("POST", "/admin/categories", { name: CATEGORY })).status, 201);
});

after(async () => {
  server.closeAllConnections();
  await new Promise((resolve) => server.close(resolve));
  await db.terminate();
});

async function call(method, route, body, token = admin) {
  const response = await fetch(baseUrl + route, {
    method,
    headers: {
      ...(body !== undefined && { "Content-Type": "application/json" }),
      ...(token && { Authorization: `Bearer ${token}` }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  return { status: response.status, body: await response.json() };
}

const newItem = (name, extra = {}) => ({
  name: `${name} ${run}`, price: 450, category: CATEGORY, ...extra,
});

async function createItem(name, extra) {
  const { status, body } = await call("POST", "/admin/menu", newItem(name, extra));
  assert.equal(status, 201, JSON.stringify(body));
  return body.item;
}

async function placeOrder(itemId, token = customer, uid = customerUid) {
  const { status, body } = await call("POST", "/placeOrder", {
    clientRequestId: `req-${Math.random().toString(36).slice(2)}-0000`,
    items: [{ id: itemId, quantity: 2, note: "" }],
    address: {
      fullName: "Test Customer", phone: "03001234567", formattedAddress: "House 12, Street 5",
    },
  }, token);
  assert.equal(status, 200, JSON.stringify(body));
  return { ...body, uid, route: `/admin/orders/${uid}/${body.orderId}` };
}

const auditFor = async (resourceId) =>
  (await db.collection("adminAudit").where("resourceId", "==", resourceId).get())
    .docs.map((doc) => doc.data());

test("every admin operation refuses signed-out and ordinary users", async () => {
  const item = await createItem("Protected", { available: true });
  const order = await placeOrder(item.id);

  const operations = [
    ["GET", "/admin/menu"], ["GET", `/admin/menu/${item.id}`],
    ["POST", "/admin/menu", newItem("Forged")],
    ["PATCH", `/admin/menu/${item.id}`, { price: 1 }],
    ["DELETE", `/admin/menu/${item.id}`], ["POST", `/admin/menu/${item.id}/restore`],
    ["GET", "/admin/categories"], ["POST", "/admin/categories", { name: "Forged" }],
    ["PATCH", path(CATEGORY), { active: false }], ["DELETE", path(CATEGORY)],
    ["GET", "/admin/orders"], ["GET", order.route],
    ["PATCH", order.route, { status: "delivered" }],
    ["GET", "/admin/pricing"], ["PATCH", "/admin/pricing", { deliveryFee: 0 }],
    ["GET", "/admin/audit"],
  ];

  for (const [method, route, body] of operations) {
    const label = `${method} ${route}`;
    assert.equal((await call(method, route, body, null)).status, 401, label);
    assert.equal((await call(method, route, body, customer)).status, 403, label);
    // An admin flag sent by the client changes nothing.
    const flagged = body && { ...body, admin: true };
    assert.equal((await call(method, `${route}?admin=true`, flagged, customer)).status, 403, label);
  }

  assert.deepEqual((await call("GET", `/admin/menu/${item.id}`)).body.item, item);
  assert.equal((await call("GET", order.route)).body.order.status, "placed");
});

test("menu: an administrator adds an item customers can order", async () => {
  const item = await createItem("Zinger", {
    price: 650.5, description: "Crispy", imageUrl: "https://example.com/z.jpg",
    available: true, maxQuantity: 5,
  });

  assert.equal(item.id, `zinger_${run}`);
  assert.equal(item.category, CATEGORY);
  assert.equal(item.price, 650.5);

  const saved = (await db.doc(`menu/${item.id}`).get()).data();
  assert.equal(saved.price, 650.5);
  assert.equal(saved.available, true);
  assert.equal((await placeOrder(item.id)).totals.subtotalCents, 130100);

  assert.equal((await createItem("Hidden")).available, false);
});

test("menu: invalid items are refused and nothing is saved", async () => {
  const good = newItem("Invalid");
  const without = (field) =>
    Object.fromEntries(Object.entries(good).filter(([key]) => key !== field));

  const bodies = [
    undefined, [], {}, without("name"), without("price"), without("category"),
    ...[0, -5, "450", null, 10.999, 1000001].map((price) => ({ ...good, price })),
    { ...good, name: "   " }, { ...good, name: "!!!" }, { ...good, name: 5 },
    { ...good, name: "x".repeat(101) },
    { ...good, imageUrl: "http://example.com/a.jpg" },
    { ...good, imageUrl: "javascript:alert(1)" },
    { ...good, imageUrl: "https://user:pass@example.com/a.jpg" },
    { ...good, available: "yes" }, { ...good, maxQuantity: 0 },
    { ...good, category: `Missing ${run}` }, { ...good, category: "All" },
    { ...good, featured: true }, { ...good, id: "chosen" }, { ...good, admin: true },
  ];

  for (const body of bodies) {
    const { status } = await call("POST", "/admin/menu", body);
    assert.equal(status, 400, JSON.stringify(body));
  }
  assert.equal((await db.doc(`menu/invalid_${run}`).get()).exists, false);
});

test("menu: duplicates are refused, also when sent at the same moment", async () => {
  await createItem("Club Wrap");
  assert.equal((await call("POST", "/admin/menu", newItem("  club   WRAP!"))).status, 409);

  const results = await Promise.all(
    [1, 2, 3].map(() => call("POST", "/admin/menu", newItem("Same Time")))
  );
  assert.deepEqual(results.map((r) => r.status).sort(), [201, 409, 409]);

  // Items added by hand can have any ID.
  await db.doc(`menu/custom-${run}`).set({ name: `Handmade ${run}`, price: 1, category: CATEGORY });
  assert.equal((await call("POST", "/admin/menu", newItem("Handmade"))).status, 409);

  const second = await createItem("Second Wrap");
  const renamed = await call("PATCH", `/admin/menu/${second.id}`, { name: `Club Wrap ${run}` });
  assert.equal(renamed.status, 409);
});

test("menu: updates change only the sent fields and are audited", async () => {
  const item = await createItem("Editable", { description: "Old" });
  const route = `/admin/menu/${item.id}`;

  const { status, body } = await call("PATCH", route, { price: 500, description: "New" });
  assert.equal(status, 200);
  assert.deepEqual(body.item, { ...item, price: 500, description: "New" });

  assert.equal((await call("PATCH", route, { available: true })).body.item.available, true);
  assert.equal((await call("PATCH", route, { available: false })).body.item.available, false);
  await call("PATCH", route, { price: 500 }); // No change, so no audit record.

  for (const bad of [{}, { price: -1 }, { archived: true }, { category: "Nope" }]) {
    assert.equal((await call("PATCH", route, bad)).status, 400, JSON.stringify(bad));
  }
  assert.equal((await call("PATCH", "/admin/menu/none", { price: 5 })).status, 404);
  assert.equal((await call("GET", "/admin/menu/a%2Fb")).status, 400);

  const records = await auditFor(item.id);
  assert.equal(records.length, 4);
  const edit = records.find((r) => r.changes.description?.to === "New");
  assert.equal(edit.adminUid, adminUid);
  assert.equal(edit.action, "menu.update");
  assert.deepEqual(edit.changes.price, { from: 450, to: 500 });
  assert.ok(edit.createdAt.toMillis() >= run - 60000);
});

test("menu: an item without a valid price cannot be made available", async () => {
  await db.doc(`menu/broken-${run}`).set({ name: `Broken ${run}`, category: CATEGORY });
  const route = `/admin/menu/broken-${run}`;

  assert.equal((await call("GET", route)).body.item.price, null);
  assert.equal((await call("PATCH", route, { available: true })).status, 412);
  assert.equal((await call("PATCH", route, { available: true, price: 90 })).status, 200);
});

test("menu: archiving stops sales, keeps past orders and can be undone", async () => {
  const item = await createItem("Seasonal", { available: true });
  const order = await placeOrder(item.id);
  const orderDoc = db.doc(`users/${customerUid}/orders/${order.orderId}`);
  const before = (await orderDoc.get()).data();

  await call("PATCH", `/admin/menu/${item.id}`, { price: 999 });
  const archived = await call("DELETE", `/admin/menu/${item.id}`);
  assert.equal(archived.status, 200);
  assert.equal(archived.body.item.archived, true);
  assert.equal(archived.body.item.available, false);

  assert.deepEqual((await orderDoc.get()).data(), before);
  const quote = await call("POST", "/quoteOrder", { items: [{ id: item.id, quantity: 1 }] }, customer);
  assert.equal(quote.status, 412);
  assert.equal((await call("PATCH", `/admin/menu/${item.id}`, { available: true })).status, 409);

  const restored = await call("POST", `/admin/menu/${item.id}/restore`);
  assert.equal(restored.body.item.archived, false);
  assert.equal(restored.body.item.available, false);
});

test("categories: create, rename with items, deactivate and delete", async () => {
  const name = `Wraps ${run}`;
  const renamed = `Rolls ${run}`;

  assert.equal((await call("POST", "/admin/categories", { name })).status, 201);
  assert.equal((await call("POST", "/admin/categories", { name: name.toUpperCase() })).status, 409);
  for (const bad of ["", "all", "a/b", 5, "x".repeat(41)]) {
    assert.equal((await call("POST", "/admin/categories", { name: bad })).status, 400, String(bad));
  }

  const item = await createItem("Rename Me", { category: name });
  assert.equal((await call("PATCH", path(name), { name: CATEGORY })).status, 409);
  assert.equal((await call("PATCH", path(name), { name: renamed })).status, 200);
  assert.equal((await call("GET", `/admin/menu/${item.id}`)).body.item.category, renamed);

  const { categories } = (await call("GET", "/admin/categories")).body;
  assert.equal(categories.some((c) => c.name === name), false);
  assert.deepEqual(categories.find((c) => c.name === renamed), {
    name: renamed, active: true, itemCount: 1, archivedItemCount: 0,
  });

  // Inactive: existing items stay as they are, new ones are refused.
  assert.equal((await call("PATCH", path(renamed), { active: false })).status, 200);
  assert.equal((await call("POST", "/admin/menu", newItem("Late", { category: renamed }))).status, 409);
  assert.equal((await call("PATCH", `/admin/menu/${item.id}`, { price: 470 })).status, 200);

  assert.equal((await call("DELETE", path(renamed))).status, 409);
  await call("PATCH", `/admin/menu/${item.id}`, { category: CATEGORY });
  assert.equal((await call("DELETE", path(renamed))).status, 200);
  assert.equal((await call("DELETE", path(renamed))).status, 404);
  assert.deepEqual(
    (await auditFor(renamed)).map((r) => r.action).sort(),
    ["category.delete", "category.update"]
  );
});

test("categories: the app's built-in groups cannot be renamed", async () => {
  await db.doc(`menu/plain-${run}`).set({ name: `Plain ${run}`, price: 5, category: "food" });
  assert.equal((await call("PATCH", path("Food"), { name: `Meals ${run}` })).status, 409);
  assert.equal((await call("PATCH", path(CATEGORY), { name: "Drinks" })).status, 409);
});

test("categories: names resolve exactly as in the Android app", () => {
  for (const [id, name, raw, expected] of [
    ["coca_cola", "Coca Cola", "food", "Drinks"], ["x", "Lassi", "beverages", "Drinks"],
    ["x", "Crispy Beef Burger", "", "Burgers"], ["x", "Club Sandwich", "Food", "Sandwiches"],
    ["x", "Biryani", "", "Food"], ["x", "Any", "burger", "Burgers"],
    ["x", "Any", "  ice   CREAM ", "Ice Cream"],
  ]) {
    assert.equal(resolveCategory(id, name, raw), expected);
  }
});

test("orders: an administrator sees all customers, page by page", async () => {
  const item = await createItem("Listed", { available: true });
  const first = await placeOrder(item.id);
  const second = await placeOrder(item.id, other, otherUid);

  const seen = [];
  let next = null;
  do {
    const after = next ? `&after=${encodeURIComponent(next)}` : "";
    const { status, body } = await call("GET", `/admin/orders?status=placed&limit=2${after}`);
    assert.equal(status, 200, JSON.stringify(body));
    seen.push(...body.orders);
    next = body.next;
  } while (next);

  const ids = seen.map((order) => order.orderId);
  assert.equal(new Set(ids).size, ids.length);
  assert.ok(ids.indexOf(second.orderId) < ids.indexOf(first.orderId));
  assert.ok(ids.includes(first.orderId));
  assert.equal("address" in seen[0], false); // Contact details only in the detail view.

  const { order } = (await call("GET", first.route)).body;
  assert.equal(order.address.phone, "03001234567");
  assert.equal(order.totals.totalCents, first.totals.totalCents);

  for (const query of ["status=lost", "limit=0", "limit=999", "after=x", "after=a/b/c"]) {
    assert.equal((await call("GET", `/admin/orders?${query}`)).status, 400, query);
  }
  assert.equal((await call("GET", `/admin/orders/${customerUid}/missing`)).status, 404);
});

test("orders: status moves in order and nothing else can change", async () => {
  const item = await createItem("Tracked", { available: true });
  const order = await placeOrder(item.id);
  const ref = db.doc(`users/${customerUid}/orders/${order.orderId}`);
  const original = (await ref.get()).data();

  assert.equal((await call("PATCH", order.route, { status: "delivered" })).status, 409);
  for (const bad of [
    { status: "lost" }, { status: "constructor" }, {}, { status: "confirmed", totals: {} },
    { totals: { totalCents: 1 } }, { items: [] },
  ]) {
    assert.equal((await call("PATCH", order.route, bad)).status, 400, JSON.stringify(bad));
  }

  const steps = ["confirmed", "preparing", "out_for_delivery", "delivered"];
  for (const status of steps) {
    const result = await call("PATCH", order.route, { status });
    assert.equal(result.status, 200);
    assert.equal(result.body.order.status, status);
  }
  assert.equal((await call("PATCH", order.route, { status: "delivered" })).status, 200);
  assert.equal((await call("PATCH", order.route, { status: "cancelled" })).status, 409);

  const { status, statusHistory, statusUpdatedAt, ...rest } = (await ref.get()).data();
  const { status: oldStatus, ...originalRest } = original;
  assert.deepEqual(rest, originalRest);
  assert.deepEqual(statusHistory.map((entry) => entry.status), steps);

  const records = await auditFor(ref.path);
  assert.equal(records.length, 4);
  assert.doesNotMatch(JSON.stringify(records), /03001234567|House 12|Test Customer|Bearer/);
});

test("orders: only one of two conflicting changes wins", async () => {
  const item = await createItem("Race", { available: true });
  const order = await placeOrder(item.id);
  await call("PATCH", order.route, { status: "confirmed" });
  await call("PATCH", order.route, { status: "preparing" });
  await call("PATCH", order.route, { status: "out_for_delivery" });

  const results = await Promise.all(
    ["delivered", "cancelled"].map((status) => call("PATCH", order.route, { status }))
  );
  assert.deepEqual(results.map((r) => r.status).sort(), [200, 409]);
});

test("pricing: defaults are unchanged and edits reach new orders only", async () => {
  const item = await createItem("Cheap", { price: 10, available: true });
  const quote = async () =>
    (await call("POST", "/quoteOrder", { items: [{ id: item.id, quantity: 2 }] }, customer)).body;

  assert.deepEqual((await call("GET", "/admin/pricing")).body.pricing, {
    deliveryFee: 2.99, freeDeliveryFrom: 30, taxPercent: 5,
  });
  assert.deepEqual((await quote()).totals, {
    subtotalCents: 2000, deliveryCents: 299, taxCents: 100, totalCents: 2399,
  });
  const oldOrder = await placeOrder(item.id);

  for (const bad of [
    {}, { deliveryFee: -1 }, { deliveryFee: "5" }, { deliveryFee: 5001 },
    { taxPercent: 51 }, { taxPercent: 1.234 }, { freeDeliveryFrom: null }, { discount: 5 },
  ]) {
    assert.equal((await call("PATCH", "/admin/pricing", bad)).status, 400, JSON.stringify(bad));
  }

  const update = { deliveryFee: 150, freeDeliveryFrom: 2000 };
  const { body } = await call("PATCH", "/admin/pricing", update);
  assert.deepEqual(body.pricing, { ...update, taxPercent: 5 });

  const changed = await quote();
  assert.equal(changed.totals.totalCents, 2000 + 15000 + 100);
  assert.deepEqual(changed.pricing, {
    deliveryFeeCents: 15000, freeDeliveryFromCents: 200000, taxPercent: 5,
  });
  assert.equal((await placeOrder(item.id)).totals.totalCents, 17100);
  assert.equal((await call("GET", oldOrder.route)).body.order.totals.totalCents, 2399);
  assert.equal((await auditFor("pricing")).length, 1);
});

test("pricing: a damaged settings document never charges a guessed amount", async () => {
  const read = async () => ({ exists: true, data: () => ({ deliveryFee: "150" }) });
  await assert.rejects(loadPricing(db, read), { status: 500 });
});

test("audit: administrators can read the log but not change it", async () => {
  const { status, body } = await call("GET", "/admin/audit?limit=2");
  assert.equal(status, 200);
  assert.equal(body.records.length, 2);
  assert.ok(body.records[0].createdAt >= body.records[1].createdAt);

  const page = await call("GET", `/admin/audit?limit=2&after=${body.next}`);
  assert.equal(page.body.records.some((r) => r.id === body.next), false);

  for (const method of ["POST", "PATCH", "DELETE"]) {
    assert.equal((await call(method, `/admin/audit/${body.next}`)).status, 404, method);
  }
});
