"use strict";

const { FieldValue, Timestamp } = require("firebase-admin/firestore");
const { ApiError } = require("../apiErrors");
const { recordAudit } = require("./audit");
const { handle, invalid, readBody, readId, readLimit, toMillis } = require("./requests");

/** Allowed steps. Delivered and cancelled orders are final. */
const NEXT_STATUSES = {
  placed: ["confirmed", "cancelled"],
  confirmed: ["preparing", "cancelled"],
  preparing: ["out_for_delivery", "cancelled"],
  out_for_delivery: ["delivered", "cancelled"],
  delivered: [],
  cancelled: [],
};
const STATUSES = Object.keys(NEXT_STATUSES);

const statusOf = (doc) => doc.get("status") || "placed";
const nextStatuses = (status) =>
  Object.hasOwn(NEXT_STATUSES, status) ? NEXT_STATUSES[status] : [];

const customerUid = (doc) => doc.ref.parent.parent.id;

function toSummary(doc) {
  const address = doc.get("addressSnapshot") || doc.get("address") || {};
  const items = doc.get("items");

  return {
    uid: customerUid(doc),
    orderId: doc.id,
    displayOrderId: doc.get("displayOrderId") || "",
    status: statusOf(doc),
    createdAt: toMillis(doc.get("createdAt")),
    customerName: address.fullName || "",
    itemCount: Array.isArray(items) ? items.length : 0,
    totals: doc.get("totals") || null,
  };
}

function toDetail(doc) {
  const history = doc.get("statusHistory");

  return {
    ...toSummary(doc),
    items: doc.get("items") || [],
    address: doc.get("addressSnapshot") || doc.get("address") || null,
    deliveryInstructions: doc.get("deliveryInstructions") || "",
    orderNotes: doc.get("orderNotes") || "",
    statusHistory: (Array.isArray(history) ? history : []).map((entry) => ({
      status: entry.status,
      at: toMillis(entry.at),
    })),
    nextStatuses: nextStatuses(statusOf(doc)),
  };
}

function addOrderRoutes(router, db) {
  const orderRef = (uid, orderId) =>
    db
      .collection("users")
      .doc(readId(uid, "customer"))
      .collection("orders")
      .doc(readId(orderId, "order"));

  const notFound = () => new ApiError(404, "not-found", "The order does not exist.");

  // Newest first across all customers: ?status=placed&limit=25&after=UID/ORDER_ID
  router.get("/orders", handle("list orders", async (req) => {
    const limit = readLimit(req.query.limit);
    const { status, after } = req.query;
    let query = db.collectionGroup("orders");

    if (status !== undefined) {
      if (!STATUSES.includes(status)) throw invalid("Unknown order status.");
      query = query.where("status", "==", status);
    }
    query = query.orderBy("createdAt", "desc");

    if (after !== undefined) {
      const [uid, orderId, ...rest] = String(after).split("/");
      if (rest.length > 0) throw invalid("The page position is invalid.");
      const last = await orderRef(uid, orderId).get();
      if (!last.exists) throw invalid("The page position is no longer valid.");
      query = query.startAfter(last);
    }

    let docs;
    try {
      ({ docs } = await query.limit(limit).get());
    } catch (error) {
      // Firestore reports a missing index as FAILED_PRECONDITION (9).
      if (error.code !== 9) throw error;
      console.error("admin list orders needs a Firestore index:", error.message);
      throw new ApiError(
        503,
        "index-required",
        "The order list needs a Firestore index. See firestore.indexes.json."
      );
    }

    const last = docs[docs.length - 1];

    return {
      orders: docs
        .filter((doc) => /^users\/[^/]+\/orders\/[^/]+$/.test(doc.ref.path))
        .map(toSummary),
      next: docs.length === limit ? `${customerUid(last)}/${last.id}` : null,
    };
  }));

  router.get("/orders/:uid/:orderId", handle("read order", async (req) => {
    const doc = await orderRef(req.params.uid, req.params.orderId).get();
    if (!doc.exists) throw notFound();
    return { order: toDetail(doc) };
  }));

  // Only the status can change. Items, prices, totals and address are never written.
  router.patch("/orders/:uid/:orderId", handle("update order", async (req) => {
    const ref = orderRef(req.params.uid, req.params.orderId);
    const { status } = readBody(req, ["status"]);
    if (!STATUSES.includes(status)) throw invalid("Unknown order status.");

    await db.runTransaction(async (tx) => {
      const doc = await tx.get(ref);
      if (!doc.exists) throw notFound();

      const current = statusOf(doc);
      if (current === status) return; // A repeated tap is not an error.

      if (!nextStatuses(current).includes(status)) {
        throw new ApiError(
          409,
          "failed-precondition",
          `An order cannot go from ${current} to ${status}.`
        );
      }

      tx.update(ref, {
        status,
        statusUpdatedAt: FieldValue.serverTimestamp(),
        statusHistory: FieldValue.arrayUnion({ status, at: Timestamp.now() }),
      });
      recordAudit(db, tx, req, {
        action: "order.status",
        resourceType: "order",
        resourceId: ref.path,
        changes: { status: { from: current, to: status } },
      });
    });

    return { order: toDetail(await ref.get()) };
  }));
}

module.exports = { addOrderRoutes };
