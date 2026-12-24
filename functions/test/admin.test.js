"use strict";

const { after, before, test } = require("node:test");
const assert = require("node:assert/strict");
const path = require("node:path");
const { execFile } = require("node:child_process");
const { PROJECT_ID } = require("./helpers");

const app = require("../index");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");

const FUNCTIONS_DIR = path.resolve(__dirname, "..");
const PASSWORD = "test-password";
const run = Date.now();

let server;
let baseUrl;

before(async () => {
  server = app.listen(0, "127.0.0.1");
  await new Promise((resolve) => server.once("listening", resolve));
  baseUrl = `http://127.0.0.1:${server.address().port}`;
});

after(async () => {
  server.closeAllConnections();
  await new Promise((resolve) => server.close(resolve));
  await getFirestore().terminate();
});

async function createUser(name, { claims, emailVerified = true } = {}) {
  const user = await getAuth().createUser({
    uid: `${name}-${run}`,
    email: `${name}-${run}@example.com`,
    password: PASSWORD,
    emailVerified,
  });
  if (claims) await getAuth().setCustomUserClaims(user.uid, claims);
  return user;
}

/** Real emulator sign-in, so the token carries the claims Firebase stored. */
async function signIn(user) {
  const response = await fetch(
    `http://${process.env.FIREBASE_AUTH_EMULATOR_HOST}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=test`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        email: user.email, password: PASSWORD, returnSecureToken: true,
      }),
    }
  );
  assert.equal(response.status, 200);
  return (await response.json()).idToken;
}

async function call(method, route, token) {
  const response = await fetch(baseUrl + route, {
    method,
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  });
  return { status: response.status, body: await response.json() };
}

function setAdmin(args, env = {}) {
  return new Promise((resolve) => {
    execFile(
      process.execPath,
      ["scripts/setAdmin.js", "--project", PROJECT_ID, ...args],
      { cwd: FUNCTIONS_DIR, env: { ...process.env, ...env } },
      (error, stdout, stderr) => resolve({ ok: !error, output: stdout + stderr })
    );
  });
}

const claimsOf = async (user) =>
  (await getAuth().getUser(user.uid)).customClaims || {};

test("no token or an invalid token is refused", async () => {
  assert.equal((await call("GET", "/admin/me")).status, 401);
  assert.equal((await call("GET", "/admin/me", "not-a-token")).status, 401);
});

test("ordinary customers are refused on every admin path", async () => {
  const token = await signIn(await createUser("customer"));

  for (const [method, route] of [
    ["GET", "/admin/me"], ["GET", "/admin/ME/"], ["GET", "/ADMIN/me"],
    ["GET", "/admin"], ["POST", "/admin/menu"], ["DELETE", "/admin/anything"],
  ]) {
    const { status, body } = await call(method, route, token);
    assert.equal(status, 403, `${method} ${route}`);
    assert.equal(body.error, "permission-denied");
  }
});

test("only the exact claim admin: true is accepted", async () => {
  for (const [name, claims] of [
    ["text", { admin: "true" }], ["number", { admin: 1 }],
    ["false", { admin: false }], ["role", { role: "admin" }],
  ]) {
    const token = await signIn(await createUser(`claim-${name}`, { claims }));
    assert.equal((await call("GET", "/admin/me", token)).status, 403, name);
  }
});

test("an admin with an unverified email is refused", async () => {
  const user = await createUser("unverified", {
    claims: { admin: true }, emailVerified: false,
  });
  assert.equal((await call("GET", "/admin/me", await signIn(user))).status, 403);
});

test("a genuine administrator is accepted", async () => {
  const token = await signIn(await createUser("admin", { claims: { admin: true } }));
  const { status, body } = await call("GET", "/admin/me", token);

  assert.equal(status, 200);
  assert.deepEqual(body, { admin: true });
  assert.equal((await call("GET", "/admin/unknown", token)).status, 404);
});

test("disabling an administrator blocks their existing token", async () => {
  const user = await createUser("disabled", { claims: { admin: true } });
  const token = await signIn(user);
  await getAuth().updateUser(user.uid, { disabled: true });

  assert.equal((await call("GET", "/admin/me", token)).status, 401);
});

test("the role script previews, grants and revokes", async () => {
  const user = await createUser("scripted", { claims: { tester: true } });
  const target = ["--uid", user.uid];

  const preview = await setAdmin([...target, "--grant"]);
  assert.ok(preview.ok, preview.output);
  assert.deepEqual(await claimsOf(user), { tester: true });

  const grant = await setAdmin([...target, "--grant", "--confirm"]);
  assert.ok(grant.ok, grant.output);
  assert.deepEqual(await claimsOf(user), { tester: true, admin: true });

  const token = await signIn(user);
  assert.equal((await call("GET", "/admin/me", token)).status, 200);

  // Revocation times have one-second precision.
  await new Promise((resolve) => setTimeout(resolve, 1100));

  const revoke = await setAdmin([...target, "--revoke", "--confirm"]);
  assert.ok(revoke.ok, revoke.output);
  assert.deepEqual(await claimsOf(user), { tester: true });
  assert.equal((await call("GET", "/admin/me", token)).status, 401);
});

test("the role script refuses unsafe use", async () => {
  const unverified = await createUser("script-unverified", { emailVerified: false });

  assert.equal((await setAdmin(["--uid", unverified.uid, "--grant", "--confirm"])).ok, false);
  assert.deepEqual(await claimsOf(unverified), {});
  assert.equal((await setAdmin(["--grant"])).ok, false);
  assert.equal((await setAdmin(["--uid", unverified.uid, "--grant", "--revoke"])).ok, false);

  const keyInProject = await setAdmin(["--uid", unverified.uid, "--grant"], {
    GOOGLE_APPLICATION_CREDENTIALS: path.join(FUNCTIONS_DIR, "example-key.json"),
  });
  assert.equal(keyInProject.ok, false);
  assert.match(keyInProject.output, /inside the project folder/);
});

test("forged unsigned tokens are refused outside the emulator", async () => {
  // A separate process without emulator settings behaves like the live server.
  const script = `
    const { fakeIdToken } = require("./test/helpers");
    delete process.env.FIREBASE_AUTH_EMULATOR_HOST;
    const server = require("./index").listen(0, "127.0.0.1", async () => {
      const response = await fetch("http://127.0.0.1:" + server.address().port + "/admin/me", {
        headers: { Authorization: "Bearer " + fakeIdToken("attacker", { admin: true }) },
      });
      console.log("status=" + response.status);
      process.exit(0);
    });`;

  const output = await new Promise((resolve) => {
    execFile(process.execPath, ["-e", script], { cwd: FUNCTIONS_DIR },
      (error, stdout, stderr) => resolve(stdout + stderr));
  });
  assert.match(output, /status=401/);
});
