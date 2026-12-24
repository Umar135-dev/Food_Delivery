"use strict";

const crypto = require("node:crypto");
const express = require("express");

const { getApps, initializeApp, cert } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { FieldValue, getFirestore } = require("firebase-admin/firestore");

const { normalizeOrder } = require("./orderMessages");
const { sendOrderNotifications } = require("./orderNotifications");

if (getApps().length === 0) {
  const serviceAccountJson = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;

  if (serviceAccountJson) {
    let serviceAccount;

    try {
      serviceAccount = JSON.parse(serviceAccountJson);
    } catch (error) {
      throw new Error(
        "FIREBASE_SERVICE_ACCOUNT_JSON is not valid JSON."
      );
    }

    initializeApp({
      credential: cert(serviceAccount),
      projectId:
        serviceAccount.project_id ||
        process.env.FIREBASE_PROJECT_ID ||
        "food-delivery-794c3",
    });
  } else {
    // Allows Application Default Credentials when configured.
    initializeApp({
      projectId: process.env.FIREBASE_PROJECT_ID || "food-delivery-794c3",
    });
  }
}

const auth = getAuth();
const db = getFirestore();

// -----------------------------------------------------------------------------
// Express configuration
// -----------------------------------------------------------------------------

const app = express();

app.disable("x-powered-by");
app.use(express.json({ limit: "1mb" }));

const PORT = Number(process.env.PORT) || 3000;

// -----------------------------------------------------------------------------
// Order configuration
// -----------------------------------------------------------------------------

// All totals use the currency minor unit (paisa for PKR).
// Current legacy values equal Rs. 2.99 delivery / Rs. 30.00 free-delivery threshold.
// Replace both values with your actual Pakistani pricing policy before production.
const DELIVERY_FEE_CENTS = 299;
const FREE_DELIVERY_FROM_CENTS = 3000;
const TAX_PERCENT = 5;
const DEFAULT_MAX_QUANTITY = 10;
const MAX_CART_LINES = 30;
const MAX_TEXT_LENGTH = 1000;
const ETA_MINUTES = 0;

// Longest time checkout waits for the email and SMS providers.
const NOTIFICATION_TIMEOUT_MS = 8000;

// -----------------------------------------------------------------------------
// HTTP error helper
// -----------------------------------------------------------------------------

class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
  }
}

function sendError(res, error, operation) {
  if (error instanceof ApiError) {
    console.warn(`${operation}: ${error.code} - ${error.message}`);

    return res.status(error.status).json({
      error: error.code,
      message: error.message,
    });
  }

  console.error(`${operation} failed:`, error);

  return res.status(500).json({
    error: "internal",
    message: "The server encountered an unexpected error. Please try again.",
  });
}

// -----------------------------------------------------------------------------
// Firebase authentication
// Android must send: Authorization: Bearer FIREBASE_ID_TOKEN
// -----------------------------------------------------------------------------

async function verifyRequestToken(req, { signInMessage, checkRevoked = false }) {
  const authHeader = req.headers.authorization || "";

  const idToken = authHeader.startsWith("Bearer ")
    ? authHeader.substring(7).trim()
    : "";

  if (!idToken) {
    throw new ApiError(
      401,
      "unauthenticated",
      signInMessage
    );
  }

  let decoded;

  try {
    decoded = await auth.verifyIdToken(idToken, checkRevoked);
  } catch (error) {
    throw new ApiError(
      401,
      "unauthenticated",
      "Your authentication token is invalid or expired. Please sign in again."
    );
  }

  return decoded;
}

async function requireSignedInUser(req) {
  const decoded = await verifyRequestToken(req, {
    signInMessage: "Please sign in before placing an order.",
  });

  if (decoded.email_verified === false) {
    throw new ApiError(
      403,
      "failed-precondition",
      "Please verify your email address before placing an order."
    );
  }

  return decoded;
}

// -----------------------------------------------------------------------------
// Administrator authorization
// The admin claim can only be set with the Admin SDK (scripts/setAdmin.js). It is
// inside the signed token, so the app or a customer cannot add it.
// -----------------------------------------------------------------------------

async function requireAdmin(req) {
  const decoded = await verifyRequestToken(req, {
    signInMessage: "Please sign in as an administrator.",
    // Also rejects disabled accounts and sessions ended by removing the role.
    checkRevoked: true,
  });

  if (decoded.admin !== true || decoded.email_verified !== true) {
    throw new ApiError(
      403,
      "permission-denied",
      "Administrator access is required."
    );
  }

  return decoded;
}

// -----------------------------------------------------------------------------
// Text validation
// -----------------------------------------------------------------------------

function cleanText(
  value,
  fieldName,
  maxLength = MAX_TEXT_LENGTH,
  required = false
) {
  if (value == null) {
    if (required) {
      throw new ApiError(
        400,
        "invalid-argument",
        `${fieldName} is required.`
      );
    }

    return "";
  }

  if (typeof value !== "string") {
    throw new ApiError(
      400,
      "invalid-argument",
      `${fieldName} must be text.`
    );
  }

  const text = value.trim();

  if (required && text.length === 0) {
    throw new ApiError(
      400,
      "invalid-argument",
      `${fieldName} is required.`
    );
  }

  if (text.length > maxLength) {
    throw new ApiError(
      400,
      "invalid-argument",
      `${fieldName} is too long.`
    );
  }

  return text;
}

// -----------------------------------------------------------------------------
// Address validation
// -----------------------------------------------------------------------------

function validateAddress(rawAddress) {
  if (
    !rawAddress ||
    typeof rawAddress !== "object" ||
    Array.isArray(rawAddress)
  ) {
    throw new ApiError(
      400,
      "invalid-argument",
      "A delivery address is required."
    );
  }

  const fullName = cleanText(
    rawAddress.fullName,
    "Full name",
    100,
    true
  );

  const phone = cleanText(
    rawAddress.phone,
    "Phone number",
    30,
    true
  );

  const pincode = cleanText(rawAddress.pincode, "Pincode", 10);
  const state = cleanText(rawAddress.state, "State", 100);
  const city = cleanText(rawAddress.city, "City", 100);
  const house = cleanText(
    rawAddress.house,
    "House or apartment",
    160
  );
  const roadArea = cleanText(
    rawAddress.roadArea,
    "Road or area",
    200
  );

  const legacyAddress = [
    house,
    roadArea,
    city,
    state,
    pincode,
  ]
    .filter((part) => part.length > 0)
    .join(", ");

  const formattedAddress = cleanText(
    rawAddress.formattedAddress ||
      rawAddress.addressLine ||
      legacyAddress,
    "Delivery address",
    500,
    true
  );

  const phoneDigits = phone.replace(/\D/g, "");

  if (phoneDigits.length < 10 || phoneDigits.length > 15) {
    throw new ApiError(
      400,
      "invalid-argument",
      "Enter a valid phone number."
    );
  }

  if (fullName.length < 2) {
    throw new ApiError(
      400,
      "invalid-argument",
      "Enter your full name."
    );
  }

  let latitude = null;
  let longitude = null;

  const hasLatitude = rawAddress.latitude != null;
  const hasLongitude = rawAddress.longitude != null;

  if (hasLatitude !== hasLongitude) {
    throw new ApiError(
      400,
      "invalid-argument",
      "Both location coordinates must be provided together."
    );
  }

  if (hasLatitude && hasLongitude) {
    latitude = rawAddress.latitude;
    longitude = rawAddress.longitude;

    if (
      typeof latitude !== "number" ||
      typeof longitude !== "number" ||
      !Number.isFinite(latitude) ||
      !Number.isFinite(longitude) ||
      latitude < -90 ||
      latitude > 90 ||
      longitude < -180 ||
      longitude > 180
    ) {
      throw new ApiError(
        400,
        "invalid-argument",
        "The delivery location coordinates are invalid."
      );
    }
  }

  return {
    label: cleanText(
      rawAddress.label || "Home",
      "Address label",
      40
    ),
    fullName,
    phone,
    formattedAddress,
    latitude,
    longitude,
    pincode,
    state,
    city,
    house,
    roadArea,
  };
}

// -----------------------------------------------------------------------------
// Cart validation
// -----------------------------------------------------------------------------

function parseRequestedItems(rawItems) {
  if (!Array.isArray(rawItems) || rawItems.length === 0) {
    throw new ApiError(
      400,
      "invalid-argument",
      "Your cart is empty."
    );
  }

  if (rawItems.length > MAX_CART_LINES) {
    throw new ApiError(
      400,
      "invalid-argument",
      `A cart can contain at most ${MAX_CART_LINES} different items.`
    );
  }

  const seenIds = new Set();

  return rawItems.map((raw, index) => {
    if (!raw || typeof raw !== "object" || Array.isArray(raw)) {
      throw new ApiError(
        400,
        "invalid-argument",
        `Cart item ${index + 1} is invalid.`
      );
    }

    const id = typeof raw.id === "string"
      ? raw.id.trim()
      : "";

    if (!id || id.includes("/") || id.length > 150) {
      throw new ApiError(
        400,
        "invalid-argument",
        `Cart item ${index + 1} has an invalid menu ID.`
      );
    }

    if (seenIds.has(id)) {
      throw new ApiError(
        400,
        "invalid-argument",
        "The cart contains the same menu item more than once."
      );
    }

    seenIds.add(id);

    if (
      !Number.isInteger(raw.quantity) ||
      raw.quantity < 1 ||
      raw.quantity > 999
    ) {
      throw new ApiError(
        400,
        "invalid-argument",
        `Quantity for ${id} is invalid.`
      );
    }

    return {
      id,
      quantity: raw.quantity,
      note: cleanText(raw.note, `Note for ${id}`, 300),
    };
  });
}

// -----------------------------------------------------------------------------
// Price validation
// -----------------------------------------------------------------------------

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

// -----------------------------------------------------------------------------
// Load and validate menu items
// Expected Firestore path: menu/{menuItemId}
// -----------------------------------------------------------------------------

async function loadValidatedLines(requestedItems, readDocument) {
  const lines = [];

  for (const requested of requestedItems) {
    const snapshot = await readDocument(
      db.collection("menu").doc(requested.id)
    );

    if (!snapshot.exists) {
      throw new ApiError(
        404,
        "not-found",
        `The menu item "${requested.id}" no longer exists.`
      );
    }

    const menu = snapshot.data() || {};

    if (menu.available !== true) {
      throw new ApiError(
        412,
        "failed-precondition",
        `${menu.name || requested.id} is currently unavailable. Please update your cart.`
      );
    }

    const maxQuantity = Number.isFinite(menu.maxQuantity)
      ? Math.max(1, Math.trunc(menu.maxQuantity))
      : DEFAULT_MAX_QUANTITY;

    if (requested.quantity > maxQuantity) {
      throw new ApiError(
        412,
        "failed-precondition",
        `The maximum available quantity for ${menu.name || requested.id} is ${maxQuantity}.`
      );
    }

    const name =
      typeof menu.name === "string" && menu.name.trim()
        ? menu.name.trim()
        : requested.id;

    const unitPriceCents = readPriceCents(menu, requested.id);
    const lineTotalCents = unitPriceCents * requested.quantity;

    if (!Number.isSafeInteger(lineTotalCents)) {
      throw new ApiError(
        412,
        "failed-precondition",
        `The total for ${name} is too large.`
      );
    }

    lines.push({
      menuItemId: requested.id,
      name,
      quantity: requested.quantity,
      unitPriceCents,
      lineTotalCents,
      note: requested.note,
    });
  }

  return lines;
}

// -----------------------------------------------------------------------------
// Calculate order totals
// -----------------------------------------------------------------------------

function calculateTotals(lines) {
  const subtotalCents = lines.reduce(
    (sum, line) => sum + line.lineTotalCents,
    0
  );

  if (
    !Number.isSafeInteger(subtotalCents) ||
    subtotalCents < 0
  ) {
    throw new ApiError(
      412,
      "failed-precondition",
      "The order subtotal is outside the supported range."
    );
  }

  const deliveryCents =
    subtotalCents === 0 ||
    subtotalCents >= FREE_DELIVERY_FROM_CENTS
      ? 0
      : DELIVERY_FEE_CENTS;

  const taxCents = Math.round(
    (subtotalCents * TAX_PERCENT) / 100
  );

  const totalCents =
    subtotalCents + deliveryCents + taxCents;

  if (
    ![deliveryCents, taxCents, totalCents]
      .every(Number.isSafeInteger)
  ) {
    throw new ApiError(
      412,
      "failed-precondition",
      "The order total is outside the supported range."
    );
  }

  return {
    subtotalCents,
    deliveryCents,
    taxCents,
    totalCents,
  };
}

// -----------------------------------------------------------------------------
// Idempotency request hash
// -----------------------------------------------------------------------------

function makeRequestHash(
  items,
  address,
  deliveryInstructions,
  orderNotes
) {
  const canonical = JSON.stringify({
    items: items.map((item) => ({
      id: item.id,
      quantity: item.quantity,
      note: item.note,
    })),
    address,
    deliveryInstructions,
    orderNotes,
  });

  return crypto
    .createHash("sha256")
    .update(canonical)
    .digest("hex");
}

// -----------------------------------------------------------------------------
// Health check
// -----------------------------------------------------------------------------

app.get("/health", (req, res) => {
  res.status(200).json({
    status: "ok",
    service: "Menu_App checkout API",
    apiContract: "pkr-orders-v2",
    supportsDisplayOrderId: true,
    storesAddressSnapshot: true,
    currencyCode: "PKR",
  });
});

// -----------------------------------------------------------------------------
// Quote order
// POST /quoteOrder
// Authorization: Bearer FIREBASE_ID_TOKEN
// -----------------------------------------------------------------------------

app.post("/quoteOrder", async (req, res) => {
  try {
    await requireSignedInUser(req);

    const requestedItems = parseRequestedItems(
      req.body && req.body.items
    );

    const lines = await db.runTransaction(
      async (transaction) => {
        return loadValidatedLines(
          requestedItems,
          (ref) => transaction.get(ref)
        );
      }
    );

    return res.status(200).json({
      totals: calculateTotals(lines),
      etaMinutes: ETA_MINUTES,
    });
  } catch (error) {
    return sendError(res, error, "quoteOrder");
  }
});

// -----------------------------------------------------------------------------
// Customer-facing order number helpers
// -----------------------------------------------------------------------------

function legacyDisplayOrderId(orderData) {
  const createdAt = orderData && orderData.createdAt;
  const createdAtMillis =
    createdAt && typeof createdAt.toMillis === "function"
      ? createdAt.toMillis()
      : createdAt instanceof Date
        ? createdAt.getTime()
        : 0;

  // Existing records get a stable, readable timestamp-based display label.
  if (createdAtMillis <= 0) return "ORD-LEGACY";
  const d = new Date(createdAtMillis);
  const pad = (value) => String(value).padStart(2, "0");
  return `ORD-${d.getUTCFullYear()}${pad(d.getUTCMonth() + 1)}${pad(d.getUTCDate())}-${pad(d.getUTCHours())}${pad(d.getUTCMinutes())}${pad(d.getUTCSeconds())}`;
}

// -----------------------------------------------------------------------------
// Order confirmation messages
// Runs only after the order is saved, and never throws: a messaging problem must
// not make a successful order look failed.
// -----------------------------------------------------------------------------

async function notifyCustomer(order, email, requestRef) {
  const unknown = { status: "unknown", destination: "", detail: "" };
  let notifications = { email: unknown, sms: unknown };
  let timer;

  try {
    const timeout = new Promise((resolve) => {
      timer = setTimeout(() => resolve(null), NOTIFICATION_TIMEOUT_MS);
    });

    const sent = await Promise.race([
      sendOrderNotifications(normalizeOrder(order), email),
      timeout,
    ]);

    if (sent) notifications = sent;

    // Remembered so a retried checkout reports this result instead of sending again.
    await requestRef.update({ notifications });
  } catch (error) {
    console.error("Order notifications failed:", error);
  } finally {
    clearTimeout(timer);
  }

  return notifications;
}

// -----------------------------------------------------------------------------
// Place order
// POST /placeOrder
// Authorization: Bearer FIREBASE_ID_TOKEN
// -----------------------------------------------------------------------------

app.post("/placeOrder", async (req, res) => {
  try {
    const { uid, email } = await requireSignedInUser(req);
    const data = req.body || {};

    const requestedItems = parseRequestedItems(data.items);
    const address = validateAddress(data.address);

    const deliveryInstructions = cleanText(
      data.deliveryInstructions,
      "Delivery instructions",
      500
    );

    const orderNotes = cleanText(
      data.orderNotes,
      "Order notes",
      1000
    );

    const clientRequestId =
      typeof data.clientRequestId === "string"
        ? data.clientRequestId.trim()
        : "";

    if (!/^[A-Za-z0-9_-]{8,100}$/.test(clientRequestId)) {
      throw new ApiError(
        400,
        "invalid-argument",
        "The checkout request ID is invalid. Please restart checkout."
      );
    }

    const requestHash = makeRequestHash(
      requestedItems,
      address,
      deliveryInstructions,
      orderNotes
    );

    const userRef = db.collection("users").doc(uid);
    const ordersRef = userRef.collection("orders");

    const requestRef = userRef
      .collection("orderRequests")
      .doc(clientRequestId);

    const newOrderRef = ordersRef.doc();

    const { isNewOrder, items, ...response } = await db.runTransaction(
      async (transaction) => {
        const previousRequest = await transaction.get(requestRef);

        // Return the previous successful order if this request was retried.
        if (previousRequest.exists) {
          const previous = previousRequest.data() || {};

          if (previous.requestHash !== requestHash) {
            throw new ApiError(
              409,
              "already-exists",
              "This checkout request was already used with different details. Return to your cart and start checkout again."
            );
          }

          if (
            typeof previous.orderId !== "string" ||
            !previous.orderId
          ) {
            throw new ApiError(
              500,
              "internal",
              "The previous checkout record is incomplete. Contact support before retrying."
            );
          }

          const existingOrderRef = ordersRef.doc(
            previous.orderId
          );

          const existingOrder = await transaction.get(
            existingOrderRef
          );

          if (!existingOrder.exists) {
            throw new ApiError(
              412,
              "failed-precondition",
              "The previous order record could not be found. Please contact support before creating another order."
            );
          }

          const existingData = existingOrder.data() || {};
          const displayOrderId =
            (typeof previous.displayOrderId === "string" && previous.displayOrderId) ||
            (typeof existingData.displayOrderId === "string" && existingData.displayOrderId) ||
            legacyDisplayOrderId(existingData);

          // Backfill the visible ID and explicit address snapshot for retried legacy orders.
          const backfill = {};
          if (!existingData.displayOrderId) {
            backfill.displayOrderId = displayOrderId;
          }
          if (!existingData.addressSnapshot && existingData.address) {
            backfill.addressSnapshot = existingData.address;
          }
          if (Object.keys(backfill).length > 0) {
            transaction.update(existingOrderRef, backfill);
          }
          if (!previous.displayOrderId) {
            transaction.update(requestRef, { displayOrderId });
          }

          return {
            isNewOrder: false,
            ...(previous.notifications && {
              notifications: previous.notifications,
            }),
            orderId: previous.orderId,
            displayOrderId,
            totals: previous.totals,
            etaMinutes: Number.isInteger(previous.etaMinutes)
              ? previous.etaMinutes
              : ETA_MINUTES,
          };
        }

        // All reads happen before transaction writes.
        const lines = await loadValidatedLines(
          requestedItems,
          (ref) => transaction.get(ref)
        );

        const totals = calculateTotals(lines);
        const orderId = newOrderRef.id;

        // A single global Firestore counter generates sequential customer-facing IDs.
        // The random document ID remains internal for Firestore references/idempotency.
        const orderCounterRef = db.collection("system").doc("orderNumberCounter");
        const counterSnapshot = await transaction.get(orderCounterRef);
        const lastOrderNumber = Number(counterSnapshot.get("lastOrderNumber") || 0);
        if (!Number.isSafeInteger(lastOrderNumber) || lastOrderNumber < 0) {
          throw new ApiError(500, "internal", "The order number counter is invalid.");
        }
        const nextOrderNumber = lastOrderNumber + 1;
        const displayOrderId = `ORD-${String(nextOrderNumber).padStart(6, "0")}`;
        const addressSnapshot = { ...address };

        transaction.set(orderCounterRef, {
          lastOrderNumber: nextOrderNumber,
          updatedAt: FieldValue.serverTimestamp(),
        }, { merge: true });

        transaction.set(newOrderRef, {
          uid,
          orderId,
          displayOrderId,
          status: "placed",
          createdAt: FieldValue.serverTimestamp(),
          items: lines,
          totals,
          // Keep address for backwards compatibility and store an explicit immutable snapshot.
          address: addressSnapshot,
          addressSnapshot,
          deliveryInstructions,
          orderNotes,
          clientRequestId,
        });

        transaction.set(requestRef, {
          orderId,
          displayOrderId,
          requestHash,
          totals,
          etaMinutes: ETA_MINUTES,
          createdAt: FieldValue.serverTimestamp(),
        });

        return {
          isNewOrder: true,
          orderId,
          displayOrderId,
          totals,
          etaMinutes: ETA_MINUTES,
          items: lines,
        };
      }
    );

    if (isNewOrder) {
      response.notifications = await notifyCustomer(
        { ...response, items, address },
        email,
        requestRef
      );
    }

    return res.status(200).json(response);
  } catch (error) {
    return sendError(res, error, "placeOrder");
  }
});

// -----------------------------------------------------------------------------
// Administrator endpoints
// Everything under /admin passes this check first, including unknown paths, so a
// new route added below cannot be left unprotected by mistake.
// -----------------------------------------------------------------------------

app.use("/admin", async (req, res, next) => {
  try {
    req.admin = await requireAdmin(req);
  } catch (error) {
    return sendError(res, error, "admin");
  }

  return next();
});

// Lets the app ask the server whether this account is an administrator.
app.get("/admin/me", (req, res) => {
  res.status(200).json({ admin: true });
});

// -----------------------------------------------------------------------------
// Unknown endpoint
// -----------------------------------------------------------------------------

app.use((req, res) => {
  return res.status(404).json({
    error: "not-found",
    message: "The requested API endpoint does not exist.",
  });
});

// -----------------------------------------------------------------------------
// Malformed JSON and other Express middleware errors
// -----------------------------------------------------------------------------

app.use((error, req, res, next) => {
  if (error instanceof SyntaxError && error.status === 400) {
    return res.status(400).json({
      error: "invalid-json",
      message: "The request contains invalid JSON.",
    });
  }

  console.error("Express error:", error);

  return res.status(500).json({
    error: "internal",
    message: "The server encountered an unexpected error.",
  });
});

// -----------------------------------------------------------------------------
// Start server
// -----------------------------------------------------------------------------

if (require.main === module) {
  app.listen(PORT, "0.0.0.0", () => {
    console.log(`Menu_App checkout API listening on port ${PORT}`);
  });
}

module.exports = app;