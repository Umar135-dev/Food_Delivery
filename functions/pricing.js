"use strict";

const { ApiError } = require("./apiErrors");

// Used until an administrator saves settings/pricing. Amounts are in PKR rupees.
// These legacy values equal Rs. 2.99 delivery, free from Rs. 30, and 5% tax.
const DEFAULT_PRICING = Object.freeze({
  deliveryFee: 2.99,
  freeDeliveryFrom: 30,
  taxPercent: 5,
});

const PRICING_LIMITS = Object.freeze({
  deliveryFee: 5000,
  freeDeliveryFrom: 1000000,
  taxPercent: 50,
});

/** True for a number from 0 to max with at most two decimals. */
function isAmount(value, max) {
  return (
    typeof value === "number" &&
    Number.isFinite(value) &&
    value >= 0 &&
    value <= max &&
    Math.abs(value * 100 - Math.round(value * 100)) < 1e-6
  );
}

const pricingRef = (db) => db.collection("settings").doc("pricing");

/** Delivery and tax settings in rupees, from a settings/pricing snapshot. */
function readPricing(snapshot) {
  if (!snapshot.exists) return { ...DEFAULT_PRICING };

  const data = snapshot.data() || {};
  const pricing = {};

  for (const [field, max] of Object.entries(PRICING_LIMITS)) {
    // Refuse to guess: a damaged document must not charge a wrong amount.
    if (!isAmount(data[field], max)) {
      throw new ApiError(
        500,
        "internal",
        "The delivery pricing settings are invalid. Please contact support."
      );
    }
    pricing[field] = data[field];
  }

  return pricing;
}

/** The same settings for order arithmetic, in paisa. */
async function loadPricing(db, readDocument) {
  const pricing = readPricing(await readDocument(pricingRef(db)));

  return {
    deliveryFeeCents: Math.round(pricing.deliveryFee * 100),
    freeDeliveryFromCents: Math.round(pricing.freeDeliveryFrom * 100),
    taxPercent: pricing.taxPercent,
  };
}

function readPriceCents(menuData, menuId) {
  // Canonical Firestore field: `price` is a numeric amount in whole PKR.
  // Convert rupees to paisa for all integer arithmetic and order snapshots.
  let rawPrice = menuData.price;

  if (rawPrice != null) {
    if (typeof rawPrice === "string") {
      rawPrice = Number(
        rawPrice.replace(/,/g, "").replace(/[^0-9.\-]/g, "")
      );
    }

    if (
      typeof rawPrice !== "number" ||
      !Number.isFinite(rawPrice) ||
      rawPrice < 0
    ) {
      throw new ApiError(
        412,
        "failed-precondition",
        `Menu item ${menuId} has an invalid PKR price.`
      );
    }

    const paisa = Math.round(rawPrice * 100);
    if (!Number.isSafeInteger(paisa)) {
      throw new ApiError(
        412,
        "failed-precondition",
        `Menu item ${menuId} has an unsupported price.`
      );
    }
    return paisa;
  }

  // Legacy fallback: priceCents is interpreted as paisa, not rupees.
  if (menuData.priceCents != null) {
    const rawPaisa =
      typeof menuData.priceCents === "string"
        ? Number(menuData.priceCents.trim())
        : menuData.priceCents;

    if (
      typeof rawPaisa !== "number" ||
      !Number.isFinite(rawPaisa) ||
      rawPaisa < 0 ||
      !Number.isSafeInteger(Math.round(rawPaisa))
    ) {
      throw new ApiError(
        412,
        "failed-precondition",
        `Menu item ${menuId} has an invalid priceCents value.`
      );
    }

    return Math.round(rawPaisa);
  }

  throw new ApiError(
    412,
    "failed-precondition",
    `Menu item ${menuId} is missing a valid numeric PKR price.`
  );
}

module.exports = {
  PRICING_LIMITS,
  isAmount,
  loadPricing,
  pricingRef,
  readPriceCents,
  readPricing,
};
