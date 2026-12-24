"use strict";

const { FieldValue } = require("firebase-admin/firestore");
const { handle, invalid, readId, readLimit, toMillis } = require("./requests");

/**
 * Adds an audit record to the transaction that makes the change, so neither can
 * be saved without the other. Never pass tokens or customer contact details.
 */
function recordAudit(db, transaction, req, { action, resourceType, resourceId, changes }) {
  transaction.create(db.collection("adminAudit").doc(), {
    adminUid: req.admin.uid,
    action,
    resourceType,
    resourceId,
    changes,
    createdAt: FieldValue.serverTimestamp(),
  });
}

/** { field: { from, to } } for the fields whose value really changes. */
function diff(before, after) {
  const changes = {};

  for (const [field, to] of Object.entries(after)) {
    const from = before[field] === undefined ? null : before[field];
    if (from !== to) changes[field] = { from, to };
  }

  return changes;
}

function addAuditRoutes(router, db) {
  // Read-only on purpose: no endpoint changes or removes audit records.
  router.get("/audit", handle("list audit", async (req) => {
    const limit = readLimit(req.query.limit);
    let query = db.collection("adminAudit").orderBy("createdAt", "desc");

    if (req.query.after !== undefined) {
      const last = await db
        .collection("adminAudit")
        .doc(readId(req.query.after, "audit record"))
        .get();
      if (!last.exists) throw invalid("The page position is no longer valid.");
      query = query.startAfter(last);
    }

    const { docs } = await query.limit(limit).get();

    return {
      records: docs.map((doc) => ({
        id: doc.id,
        ...doc.data(),
        createdAt: toMillis(doc.get("createdAt")),
      })),
      next: docs.length === limit ? docs[docs.length - 1].id : null,
    };
  }));
}

module.exports = { addAuditRoutes, diff, recordAudit };
