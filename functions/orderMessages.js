"use strict";

/**
 * Builds the order confirmation email and SMS text.
 * Pure functions only (no Firebase code), so it is easy to test and to change the wording.
 */

// Change this to your app's name. It appears in the email subject, header and the SMS.
const APP_NAME = "Menu App";

// Same brand colours as the app.
const BRAND_GOLD = "#F9C20E";
const BRAND_INK = "#1A1206";

function esc(value) {
  return String(value === undefined || value === null ? "" : value)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

/** 120000 -> "Rs. 1,200"   (amounts are stored in cents, like totalCents in the app) */
function formatMoney(cents) {
  const rupees = Number(cents || 0) / 100;
  const whole = Number.isInteger(rupees);

  return (
    "Rs. " +
    rupees.toLocaleString("en-US", {
      minimumFractionDigits: whole ? 0 : 2,
      maximumFractionDigits: 2,
    })
  );
}

/** "03001234567" -> "+923001234567". Returns null if it is not an 11-digit 03xx mobile number. */
function toPakistanE164(phone) {
  const digits = String(phone || "").replace(/[^0-9]/g, "");

  return /^03[0-9]{9}$/.test(digits)
    ? "+92" + digits.slice(1)
    : null;
}

/**
 * Reads an order document into one clean shape.
 *
 * ASSUMED order document (change the names here if yours differ):
 *   displayOrderId : "ORD-000123"
 *   userId         : Firebase Auth uid of the customer
 *   items          : [{ name, quantity, unitPriceCents }]
 *   totals         : { totalCents }
 *   etaMinutes     : 35
 *   address        : { fullName, phone, formattedAddress }
 */
function normalizeOrder(raw, docId) {
  const data = raw || {};
  const address = data.address || data.deliveryAddress || {};
  const items = Array.isArray(data.items) ? data.items : [];
  const totals = data.totals || {};

  return {
    id: String(data.displayOrderId || data.orderNumber || docId || ""),
    uid: data.userId || data.uid || data.customerId || null,
    email: data.email || data.customerEmail || null,
    name: String(address.fullName || data.customerName || ""),
    phone: String(address.phone || data.phone || ""),
    addressLine: String(
      address.formattedAddress ||
      address.summary ||
      data.addressSummary ||
      ""
    ),
    etaMinutes: Number(data.etaMinutes || 0),
    totalCents: Number(
      totals.totalCents !== undefined
        ? totals.totalCents
        : data.totalCents || 0
    ),
    items: items.map((it) => {
      const qty =
        Number(
          it.quantity !== undefined
            ? it.quantity
            : it.qty
        ) || 1;

      const unit =
        it.unitPriceCents !== undefined
          ? it.unitPriceCents
          : it.priceCents;

      const line =
        it.lineTotalCents !== undefined
          ? Number(it.lineTotalCents)
          : unit !== undefined && unit !== null
            ? Number(unit) * qty
            : null;

      return {
        name: String(it.name || it.title || "Item"),
        qty,
        lineCents: line,
      };
    }),
  };
}

function eta(order) {
  return order.etaMinutes > 0
    ? "about " + order.etaMinutes + " minutes"
    : "";
}

function buildEmail(order) {
  const subject =
    "Order #" + order.id + " received - " + APP_NAME;

  const greeting = order.name
    ? "Hi " + order.name + ","
    : "Hi,";

  // Plain text version
  const lines = [];

  lines.push(greeting, "");

  lines.push(
    "Thank you for your order. We have received it and it is being prepared.",
    ""
  );

  lines.push("Order #" + order.id);

  for (const it of order.items) {
    lines.push(
      "  " +
      it.qty +
      " x " +
      it.name +
      (it.lineCents !== null
        ? "  -  " + formatMoney(it.lineCents)
        : "")
    );
  }

  lines.push("", "Total: " + formatMoney(order.totalCents));

  if (order.addressLine) {
    lines.push("Delivering to: " + order.addressLine);
  }

  if (eta(order)) {
    lines.push("Estimated delivery: " + eta(order));
  }

  lines.push(
    "",
    'You can follow this order under "View my orders" in the app.',
    "",
    "- " + APP_NAME
  );

  const text = lines.join("\n");

  // HTML version
  const rows = order.items
    .map(
      (it) =>
        '<tr><td style="padding:6px 0;color:' +
        BRAND_INK +
        ';">' +
        esc(it.qty) +
        " &times; " +
        esc(it.name) +
        '</td><td style="padding:6px 0;text-align:right;color:' +
        BRAND_INK +
        ';">' +
        (it.lineCents !== null
          ? esc(formatMoney(it.lineCents))
          : "") +
        "</td></tr>"
    )
    .join("");

  const html =
    '<div style="background:#FAFAFA;padding:24px 12px;font-family:Arial,Helvetica,sans-serif;">' +
    '<div style="max-width:480px;margin:0 auto;background:#FFFFFF;border-radius:16px;overflow:hidden;border:1px solid #EEEEEE;">' +
    '<div style="background:#0A0A0A;padding:20px 24px;">' +
    '<div style="color:' +
    BRAND_GOLD +
    ';font-size:20px;font-weight:bold;">' +
    esc(APP_NAME) +
    "</div>" +
    "</div>" +
    '<div style="padding:24px;color:' +
    BRAND_INK +
    ';">' +
    '<p style="margin:0 0 8px 0;font-size:16px;">' +
    esc(greeting) +
    "</p>" +
    '<p style="margin:0 0 16px 0;font-size:15px;">Thank you for your order. We have received it and it is being prepared.</p>' +
    '<p style="margin:0 0 8px 0;font-size:14px;"><strong>Order #' +
    esc(order.id) +
    "</strong></p>" +
    '<table style="width:100%;border-collapse:collapse;font-size:14px;">' +
    rows +
    '<tr><td style="padding:10px 0 0 0;border-top:1px solid #EEEEEE;font-weight:bold;">Total</td>' +
    '<td style="padding:10px 0 0 0;border-top:1px solid #EEEEEE;text-align:right;font-weight:bold;">' +
    esc(formatMoney(order.totalCents)) +
    "</td></tr></table>" +
    (order.addressLine
      ? '<p style="margin:16px 0 0 0;font-size:14px;"><strong>Delivering to:</strong><br>' +
        esc(order.addressLine) +
        "</p>"
      : "") +
    (eta(order)
      ? '<p style="margin:12px 0 0 0;font-size:14px;"><strong>Estimated delivery:</strong> ' +
        esc(eta(order)) +
        "</p>"
      : "") +
    '<p style="margin:20px 0 0 0;font-size:13px;color:#70675A;">You can follow this order under &ldquo;View my orders&rdquo; in the app.</p>' +
    "</div></div></div>";

  return {
    subject,
    text,
    html,
  };
}

function buildSms(order) {
  const eta_ =
    order.etaMinutes > 0
      ? " Est. " + order.etaMinutes + " min."
      : "";

  const head =
    APP_NAME +
    ": Order #" +
    order.id +
    " received. Items: ";

  const tail =
    ". Total " +
    formatMoney(order.totalCents) +
    "." +
    eta_ +
    " Thank you!";

  // Include actual food names and quantities.
  const list = order.items
    .map((it) => it.qty + " x " + it.name)
    .join(", ");

  return head + list + tail;
}

module.exports = {
  APP_NAME,
  formatMoney,
  toPakistanE164,
  normalizeOrder,
  buildEmail,
  buildSms,
};
