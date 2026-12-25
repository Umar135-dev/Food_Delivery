"use strict";

const { after, before, test } = require("node:test");
const assert = require("node:assert/strict");
const { createHash } = require("node:crypto");
const http = require("node:http");
const { CRC32C } = require("@google-cloud/storage");
const { fakeIdToken } = require("./helpers");

// Stands in for Cloud Storage: keeps uploads in memory. Nothing leaves this computer.
const uploads = [];
let storageFails = false;
const storage = http.createServer((req, res) => {
  const chunks = [];
  req.on("data", (chunk) => chunks.push(chunk));
  req.on("end", () => {
    if (storageFails) {
      res.writeHead(404, { "Content-Type": "application/json" });
      return res.end(JSON.stringify({ error: { code: 404, message: "No bucket" } }));
    }
    const body = Buffer.concat(chunks);
    uploads.push({ url: req.url, body });

    // Like the real service, answer with checksums of the file part of the request.
    const fileStart = body.lastIndexOf("\r\n\r\n") + 4;
    const file = body.subarray(fileStart, body.lastIndexOf("\r\n--"));
    const crc32c = new CRC32C();
    crc32c.update(file);
    res.writeHead(200, { "Content-Type": "application/json" });
    return res.end(JSON.stringify({
      crc32c: crc32c.toString(),
      md5Hash: createHash("md5").update(file).digest("base64"),
    }));
  });
});

const app = require("../index");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");

const db = getFirestore();
const adminUid = `image-admin-${Date.now()}`;
const customerUid = `image-customer-${Date.now()}`;
const JPEG = Buffer.concat([Buffer.from([0xff, 0xd8, 0xff, 0xe0]), Buffer.alloc(500, 7)]);

let server;
let baseUrl;

before(async () => {
  for (const uid of [adminUid, customerUid]) {
    await getAuth().createUser({ uid, email: `${uid}@example.com`, emailVerified: true });
  }
  storage.listen(0, "127.0.0.1");
  await new Promise((resolve) => storage.once("listening", resolve));
  process.env.STORAGE_EMULATOR_HOST = `http://127.0.0.1:${storage.address().port}`;

  server = app.listen(0, "127.0.0.1");
  await new Promise((resolve) => server.once("listening", resolve));
  baseUrl = `http://127.0.0.1:${server.address().port}`;
});

after(async () => {
  for (const each of [server, storage]) {
    each.closeAllConnections();
    await new Promise((resolve) => each.close(resolve));
  }
  await db.terminate();
});

async function upload(body, token = fakeIdToken(adminUid, { admin: true })) {
  const response = await fetch(`${baseUrl}/admin/images`, {
    method: "POST",
    headers: {
      "Content-Type": "image/jpeg",
      ...(token && { Authorization: `Bearer ${token}` }),
    },
    body,
  });
  return { status: response.status, body: await response.json() };
}

test("images: signed-out and ordinary users cannot upload", async () => {
  assert.equal((await upload(JPEG, null)).status, 401);
  assert.equal((await upload(JPEG, fakeIdToken(customerUid))).status, 403);
  assert.equal(uploads.length, 0);
});

test("images: an administrator's upload is stored, linked and audited", async () => {
  const { status, body } = await upload(JPEG);
  assert.equal(status, 201, JSON.stringify(body));
  assert.match(
    body.imageUrl,
    /^https:\/\/firebasestorage\.googleapis\.com\/v0\/b\/demo-menu-app\.firebasestorage\.app\/o\/menu-images%2F[0-9a-f-]{36}\.jpg\?alt=media&token=[0-9a-f-]{36}$/
  );

  assert.equal(uploads.length, 1);
  assert.ok(uploads[0].body.includes(JPEG));
  assert.ok(uploads[0].body.includes(new URL(body.imageUrl).searchParams.get("token")));

  const records = await db.collection("adminAudit").where("adminUid", "==", adminUid).get();
  assert.deepEqual(records.docs.map((doc) => doc.get("action")), ["image.upload"]);
});

test("images: other files and oversized images are refused", async () => {
  const count = uploads.length;
  assert.equal((await upload(Buffer.from("<html><script>alert(1)</script></html>"))).status, 400);
  assert.equal((await upload(Buffer.alloc(0))).status, 400);
  assert.equal((await upload(Buffer.concat([JPEG, Buffer.alloc(4 * 1024 * 1024)]))).status, 413);
  assert.equal(uploads.length, count);
});

test("images: a storage problem gives a clear error", async () => {
  storageFails = true;
  const { status, body } = await upload(JPEG);
  assert.equal(status, 503);
  assert.match(body.message, /paste an image link/);
});
