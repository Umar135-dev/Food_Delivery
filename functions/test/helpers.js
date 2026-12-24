"use strict";

// Shared setup for tests that run only against the local Firebase emulators.

const PROJECT_ID = "demo-menu-app";

for (const name of ["FIRESTORE_EMULATOR_HOST", "FIREBASE_AUTH_EMULATOR_HOST"]) {
  if (!/^(127\.0\.0\.1|localhost):\d+$/.test(process.env[name] || "")) {
    throw new Error(`${name} is not local. Run these tests with "npm test".`);
  }
}

// Never let real credentials or a real project reach the code under test.
delete process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
delete process.env.GOOGLE_APPLICATION_CREDENTIALS;
process.env.FIREBASE_PROJECT_ID = PROJECT_ID;

/** Unsigned ID token. Only the emulators accept these. */
function fakeIdToken(uid, claims = {}) {
  const now = Math.floor(Date.now() / 1000);
  const encode = (value) =>
    Buffer.from(JSON.stringify(value)).toString("base64url");

  const payload = {
    iss: `https://securetoken.google.com/${PROJECT_ID}`,
    aud: PROJECT_ID,
    sub: uid,
    user_id: uid,
    iat: now,
    auth_time: now,
    exp: now + 3600,
    email_verified: true,
    firebase: { sign_in_provider: "password", identities: {} },
    ...claims,
  };

  return `${encode({ alg: "none", typ: "JWT" })}.${encode(payload)}.`;
}

module.exports = { PROJECT_ID, fakeIdToken };
