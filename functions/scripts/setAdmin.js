"use strict";

/**
 * Grants or removes the administrator role. Run it on your own computer only.
 *
 *   node scripts/setAdmin.js --project PROJECT_ID --uid USER_UID --grant
 *   node scripts/setAdmin.js --project PROJECT_ID --uid USER_UID --revoke
 *
 * It only shows what would change. Add --confirm to apply it.
 *
 * Credentials: set GOOGLE_APPLICATION_CREDENTIALS to a service account key file
 * stored OUTSIDE this project folder. The key is never read from the project.
 */

const path = require("node:path");
const { parseArgs } = require("node:util");
const { applicationDefault, initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");

const PROJECT_ROOT = path.resolve(__dirname, "..", "..");

function readOptions() {
  const { values } = parseArgs({
    options: {
      project: { type: "string" },
      uid: { type: "string" },
      grant: { type: "boolean", default: false },
      revoke: { type: "boolean", default: false },
      confirm: { type: "boolean", default: false },
    },
  });

  if (!values.project || !values.uid || values.grant === values.revoke) {
    throw new Error(
      "Usage: node scripts/setAdmin.js --project PROJECT_ID --uid USER_UID (--grant | --revoke) [--confirm]"
    );
  }

  return values;
}

function assertKeyIsOutsideProject() {
  const keyPath = process.env.GOOGLE_APPLICATION_CREDENTIALS;
  if (!keyPath) return;

  const relative = path.relative(PROJECT_ROOT, path.resolve(keyPath));
  const isInside = !relative.startsWith("..") && !path.isAbsolute(relative);

  if (isInside) {
    throw new Error(
      "The service account key is inside the project folder. Move it somewhere private outside the project first."
    );
  }
}

async function main() {
  const options = readOptions();
  assertKeyIsOutsideProject();

  const usesEmulator = Boolean(process.env.FIREBASE_AUTH_EMULATOR_HOST);
  initializeApp({
    projectId: options.project,
    ...(!usesEmulator && { credential: applicationDefault() }),
  });

  const auth = getAuth();
  const user = await auth.getUser(options.uid);
  const { admin, ...otherClaims } = user.customClaims || {};

  if (options.grant && (user.disabled || !user.emailVerified)) {
    throw new Error("Only an enabled account with a verified email can be an administrator.");
  }

  console.log(`Project: ${options.project}`);
  console.log(`Account: ${user.email || "(no email)"} (${user.uid})`);
  console.log(`Administrator: ${admin === true} -> ${options.grant}`);

  if (!options.confirm) {
    console.log("Nothing was changed. Run again with --confirm to apply this.");
    return;
  }

  await auth.setCustomUserClaims(
    user.uid,
    options.grant ? { ...otherClaims, admin: true } : otherClaims
  );

  if (options.revoke) {
    // Ends existing sessions, so an old administrator token stops working at once.
    await auth.revokeRefreshTokens(user.uid);
  }

  console.log("Done. The user must sign out and sign in again.");
}

main().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
