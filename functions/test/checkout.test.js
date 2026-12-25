"use strict";

const { after, before, beforeEach, test } = require("node:test");
const assert = require("node:assert/strict");
const { fakeIdToken } = require("./helpers");

// Twilio is replaced below, and the SMTP port is closed so email always fails.
Object.assign(process.env, {
  TWILIO_ACCOUNT_SID: "test", TWILIO_AUTH_TOKEN: "test", TWILIO_FROM: "+10000000000",
  SMTP_HOST: "127.0.0.1", SMTP_PORT: "1", SMTP_USER: "test", SMTP_PASS: "test",
  SMTP_FROM: "test@example.com",
});

const app = require("../index");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");

const db = getFirestore();
const realFetch = global.fetch;
const uid = `checkout-customer-${Date.now()}`;
const token = fakeIdToken(uid, { email: "customer@example.com" });

let server;
let baseUrl;
let smsBodies;
let twilioStatus;

before(async () => {
  global.fetch = async (url, options) => {
    if (!String(url).startsWith("https://api.twilio.com/")) {
      return realFetch(url, options);
    }
    smsBodies.push(new URLSearchParams(options.body));
    return new Response("{}", { status: twilioStatus });
  };

  await getAuth().createUser({ uid, email: `${uid}@example.com`, emailVerified: true });
  await db.doc("menu/test_burger").set({ name: "Test Burger", price: 450, available: true });
  await db.doc("menu/test_sold_out").set({ name: "Sold Out", price: 450, available: false });

  server = app.listen(0, "127.0.0.1");
  await new Promise((resolve) => server.once("listening", resolve));
  baseUrl = `http://127.0.0.1:${server.address().port}`;
});

beforeEach(() => {
  smsBodies = [];
  twilioStatus = 201;
});

after(async () => {
  global.fetch = realFetch;
  server.closeAllConnections();
  await new Promise((resolve) => server.close(resolve));
  await db.terminate();
});

async function post(path, body, idToken = token) {
  const response = await fetch(baseUrl + path, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      ...(idToken && { Authorization: `Bearer ${idToken}` }),
    },
    body: JSON.stringify(body),
  });
  return { status: response.status, body: await response.json() };
}

const order = (clientRequestId, itemId = "test_burger") => ({
  clientRequestId,
  items: [{ id: itemId, quantity: 2, note: "" }],
  address: {
    fullName: "Test Customer", phone: "03001234567",
    formattedAddress: "House 12, Street 5",
  },
});

const orderCount = async () =>
  (await db.collection(`users/${uid}/orders`).get()).size;

test("a saved order sends one SMS and survives a failed email", async () => {
  const { status, body } = await post("/placeOrder", order("request-0001"));

  assert.equal(status, 200);
  assert.deepEqual(
    Object.keys(body).sort(),
    ["displayOrderId", "etaMinutes", "notifications", "orderId", "totals"]
  );
  assert.equal(body.totals.subtotalCents, 90000);
  assert.equal(body.notifications.sms.status, "sent");
  assert.equal(body.notifications.email.status, "failed");
  assert.equal(body.notifications.email.destination, "c***@example.com");

  assert.equal(smsBodies.length, 1);
  assert.equal(smsBodies[0].get("To"), "+923001234567");
  assert.match(smsBodies[0].get("Body"), /2 x Test Burger/);
  assert.ok(smsBodies[0].get("Body").includes(body.displayOrderId));

  const saved = await db.doc(`users/${uid}/orders/${body.orderId}`).get();
  assert.equal(saved.get("status"), "placed");
});

test("a retried request returns the same order without sending again", async () => {
  const first = await post("/placeOrder", order("request-0002"));
  const count = await orderCount();
  const second = await post("/placeOrder", order("request-0002"));

  assert.equal(second.status, 200);
  assert.deepEqual(second.body, first.body);
  assert.equal(await orderCount(), count);
  assert.equal(smsBodies.length, 1);
});

test("a failed SMS does not fail the order", async () => {
  twilioStatus = 500;
  const { status, body } = await post("/placeOrder", order("request-0003"));

  assert.equal(status, 200);
  assert.equal(body.notifications.sms.status, "failed");
});

test("rejected orders send nothing", async () => {
  const signedOut = await post("/placeOrder", order("request-0004"), null);
  const soldOut = await post("/placeOrder", order("request-0005", "test_sold_out"));
  const unverified = await post(
    "/placeOrder",
    order("request-0006"),
    fakeIdToken(uid, { email_verified: false })
  );

  assert.equal(signedOut.status, 401);
  assert.equal(soldOut.status, 412);
  assert.equal(unverified.status, 403);
  assert.equal(smsBodies.length, 0);
});

test("quoteOrder still returns server totals", async () => {
  const { status, body } = await post("/quoteOrder", { items: order("x").items });

  assert.equal(status, 200);
  assert.equal(body.totals.subtotalCents, 90000);
});
