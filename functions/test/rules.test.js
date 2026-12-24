"use strict";

const { before, test } = require("node:test");
const assert = require("node:assert/strict");
const { PROJECT_ID, fakeIdToken } = require("./helpers");

const ROOT = `projects/${PROJECT_ID}/databases/(default)/documents`;
const BASE = `http://${process.env.FIRESTORE_EMULATOR_HOST}/v1/${ROOT}`;

const ALICE = fakeIdToken("alice");
const BOB = fakeIdToken("bob");
const OWNER = "owner"; // Emulator-only token that bypasses rules, like the Admin SDK.

function toValue(value) {
  if (typeof value === "string") return { stringValue: value };
  if (typeof value === "boolean") return { booleanValue: value };
  return { doubleValue: value };
}

function toFields(data) {
  return Object.fromEntries(
    Object.entries(data).map(([key, value]) => [key, toValue(value)])
  );
}

async function request(token, method, url, body) {
  const response = await fetch(url, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(token && { Authorization: `Bearer ${token}` }),
    },
    body: body && JSON.stringify(body),
  });
  await response.text();
  return response.status;
}

const read = (token, path) => request(token, "GET", `${BASE}/${path}`);
const remove = (token, path) => request(token, "DELETE", `${BASE}/${path}`);
const write = (token, path, data) =>
  request(token, "PATCH", `${BASE}/${path}`, { fields: toFields(data) });

/** Full replace with a server timestamp, exactly like AddressRepository.save(). */
const saveAddress = (token, path, data) =>
  request(token, "POST", `${BASE}:commit`, {
    writes: [{
      update: { name: `${ROOT}/${path}`, fields: toFields(data) },
      updateTransforms: [
        { fieldPath: "updatedAt", setToServerValue: "REQUEST_TIME" },
      ],
    }],
  });

const ADDRESS = {
  label: "Home", fullName: "Alice Khan", phone: "03001234567", pincode: "",
  state: "", city: "", house: "", roadArea: "House 12, Street 5",
  formattedAddress: "House 12, Street 5", latitude: 33.6, longitude: 73.1,
};

const ORDER = "users/alice/orders/order1";
const SAVED_ADDRESS = "users/alice/addresses/seeded";

before(async () => {
  assert.equal(await write(OWNER, "menu/burger", { name: "Burger", price: 450 }), 200);
  assert.equal(await write(OWNER, ORDER, { status: "placed" }), 200);
  assert.equal(await write(OWNER, SAVED_ADDRESS, ADDRESS), 200);
  assert.equal(await write(OWNER, "users/alice/orderRequests/r1", { orderId: "order1" }), 200);
  assert.equal(await write(OWNER, "system/orderNumberCounter", { lastOrderNumber: 1 }), 200);
});

test("menu: signed-in users read, nobody writes", async () => {
  assert.equal(await read(ALICE, "menu/burger"), 200);
  assert.equal(await read(ALICE, "menu"), 200);
  assert.equal(await read(null, "menu/burger"), 403);
  assert.equal(await write(ALICE, "menu/burger", { price: 1 }), 403);
  assert.equal(await write(ALICE, "menu/new", { price: 1 }), 403);
  assert.equal(await remove(ALICE, "menu/burger"), 403);
});

test("orders: the owner reads, other people cannot", async () => {
  assert.equal(await read(ALICE, ORDER), 200);
  assert.equal(await read(ALICE, "users/alice/orders"), 200);
  assert.equal(await read(BOB, ORDER), 403);
  assert.equal(await read(BOB, "users/alice/orders"), 403);
  assert.equal(await read(null, ORDER), 403);
});

test("orders: customers cannot create, change or delete them", async () => {
  assert.equal(await write(ALICE, "users/alice/orders/forged", { status: "placed" }), 403);
  assert.equal(await write(ALICE, ORDER, { status: "delivered" }), 403);
  assert.equal(await remove(ALICE, ORDER), 403);
});

test("addresses: the owner saves, reads and deletes", async () => {
  const path = "users/alice/addresses/new";
  const { latitude, longitude, ...typedAddress } = ADDRESS;

  assert.equal(await saveAddress(ALICE, path, ADDRESS), 200);
  assert.equal(await saveAddress(ALICE, path, typedAddress), 200);
  assert.equal(await read(ALICE, "users/alice/addresses"), 200);
  assert.equal(await remove(ALICE, path), 200);
});

test("addresses: other people have no access", async () => {
  assert.equal(await read(BOB, SAVED_ADDRESS), 403);
  assert.equal(await saveAddress(BOB, SAVED_ADDRESS, ADDRESS), 403);
  assert.equal(await remove(BOB, SAVED_ADDRESS), 403);
  assert.equal(await saveAddress(null, SAVED_ADDRESS, ADDRESS), 403);
});

test("addresses: invalid data is rejected", async () => {
  const path = "users/alice/addresses/bad";

  assert.equal(await saveAddress(ALICE, path, { ...ADDRESS, admin: true }), 403);
  assert.equal(await saveAddress(ALICE, path, { ...ADDRESS, fullName: 5 }), 403);
  assert.equal(await saveAddress(ALICE, path, { ...ADDRESS, fullName: "x".repeat(101) }), 403);
  assert.equal(await saveAddress(ALICE, path, { ...ADDRESS, latitude: "33" }), 403);
  assert.equal(await write(ALICE, path, ADDRESS), 403); // No server timestamp.
});

test("server-only and unknown paths are closed", async () => {
  for (const path of [
    "users/alice",
    "users/alice/orderRequests/r1",
    "system/orderNumberCounter",
    "system/menuCategories",
    "settings/pricing",
    "adminAudit/record1",
    "anything/else",
  ]) {
    assert.equal(await read(ALICE, path), 403, `read ${path}`);
    assert.equal(await write(ALICE, path, { admin: true }), 403, `write ${path}`);
  }
});
