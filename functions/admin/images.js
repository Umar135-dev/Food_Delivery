"use strict";

const crypto = require("node:crypto");
const express = require("express");
const { ApiError } = require("../apiErrors");
const { recordAudit } = require("./audit");
const { handle, invalid } = require("./requests");

// Vercel refuses requests above 4.5 MB. The app sends much smaller, resized photos.
const MAX_BYTES = 4 * 1024 * 1024;

/** The real type from the first bytes; the client's Content-Type is not trusted. */
function detectType(bytes) {
  const text = (start, end) => bytes.toString("latin1", start, end);

  if (bytes.length < 16) return null;
  if (text(0, 3) === "\xff\xd8\xff") return { mime: "image/jpeg", extension: "jpg" };
  if (text(0, 8) === "\x89PNG\r\n\x1a\n") return { mime: "image/png", extension: "png" };
  if (text(0, 4) === "RIFF" && text(8, 12) === "WEBP") {
    return { mime: "image/webp", extension: "webp" };
  }
  return null;
}

function openBucket() {
  // Loaded on first use, so a storage problem can never stop checkout from starting.
  const { getStorage } = require("firebase-admin/storage");
  const projectId = process.env.FIREBASE_PROJECT_ID || "food-delivery-794c3";

  return getStorage().bucket(
    process.env.FIREBASE_STORAGE_BUCKET || `${projectId}.firebasestorage.app`
  );
}

const parseImage = express.raw({ type: () => true, limit: MAX_BYTES });

function addImageRoutes(router, db) {
  // The body is the image file itself. Runs after requireAdmin, so nobody else's
  // upload is even read. Returns the https address to save as the item's imageUrl.
  router.post("/images", (req, res, next) => {
    parseImage(req, res, (error) => {
      req.uploadError = error;
      next();
    });
  }, handle("upload image", async (req) => {
    if (req.uploadError) {
      throw req.uploadError.type === "entity.too.large"
        ? new ApiError(413, "too-large", "The image is too large. The limit is 4 MB.")
        : invalid("The image could not be read.");
    }

    const type = Buffer.isBuffer(req.body) ? detectType(req.body) : null;
    if (!type) throw invalid("Send a JPEG, PNG or WebP image.");

    const path = `menu-images/${crypto.randomUUID()}.${type.extension}`;
    const token = crypto.randomUUID();
    let bucketName;

    try {
      const bucket = openBucket();
      bucketName = bucket.name;
      await bucket.file(path).save(req.body, {
        resumable: false,
        contentType: type.mime,
        metadata: {
          cacheControl: "public, max-age=31536000, immutable",
          metadata: { firebaseStorageDownloadTokens: token },
        },
      });
    } catch (error) {
      console.error("admin upload image: storage failed:", error.message);
      throw new ApiError(
        503,
        "storage-unavailable",
        "The image could not be stored. Check Firebase Storage, or paste an image link instead."
      );
    }

    await db.runTransaction(async (tx) => recordAudit(db, tx, req, {
      action: "image.upload",
      resourceType: "image",
      resourceId: path,
      changes: { bytes: { from: null, to: req.body.length } },
    }));

    return {
      imageUrl:
        `https://firebasestorage.googleapis.com/v0/b/${bucketName}/o/` +
        `${encodeURIComponent(path)}?alt=media&token=${token}`,
    };
  }, 201));
}

module.exports = { addImageRoutes };
