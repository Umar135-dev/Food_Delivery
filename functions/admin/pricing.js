"use strict";

const { FieldValue } = require("firebase-admin/firestore");
const { PRICING_LIMITS, isAmount, pricingRef, readPricing } = require("../pricing");
const { diff, recordAudit } = require("./audit");
const { handle, invalid, readBody } = require("./requests");

function addPricingRoutes(router, db) {
  router.get("/pricing", handle("read pricing", async () => ({
    pricing: readPricing(await pricingRef(db).get()),
  })));

  // Applies to new quotes and orders only. Saved orders keep their own totals.
  router.patch("/pricing", handle("update pricing", async (req) => {
    const body = readBody(req, Object.keys(PRICING_LIMITS));

    for (const [field, value] of Object.entries(body)) {
      if (!isAmount(value, PRICING_LIMITS[field])) {
        throw invalid(
          `${field} must be a number from 0 to ${PRICING_LIMITS[field]}, with at most two decimals.`
        );
      }
    }

    return db.runTransaction(async (tx) => {
      const current = readPricing(await tx.get(pricingRef(db)));
      const pricing = { ...current, ...body };
      const changes = diff(current, body);

      if (Object.keys(changes).length > 0) {
        tx.set(pricingRef(db), {
          ...pricing,
          updatedAt: FieldValue.serverTimestamp(),
        });
        recordAudit(db, tx, req, {
          action: "pricing.update",
          resourceType: "settings",
          resourceId: "pricing",
          changes,
        });
      }

      return { pricing };
    });
  }));
}

module.exports = { addPricingRoutes };
