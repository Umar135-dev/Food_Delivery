"use strict";



const nodemailer = require("nodemailer");

const {
  buildEmail,
  buildSms,
  toPakistanE164,
} = require("./orderMessages");

function maskEmail(value) {
  const email = String(value || "").trim();
  const at = email.lastIndexOf("@");

  if (at <= 0) return "";

  const local = email.slice(0, at);

  const visible =
    local.length > 1
      ? local.slice(0, 1) + "***"
      : local + "***";

  return visible + email.slice(at);
}

function maskPhone(value) {
  const digits = String(value || "").replace(/\D/g, "");

  if (digits.length < 7) return "";

  return digits.slice(0, 4) + "*****" + digits.slice(-2);
}

function channelResult(status, destination, detail) {
  return {
    status,
    destination: destination || "",
    detail: detail || "",
  };
}

// ------------------------------------------------------------
// Send order confirmation email
// ------------------------------------------------------------

async function sendOrderEmail(order, customerEmail) {
  const email = String(customerEmail || "").trim();
  const destination = maskEmail(email);

  if (!email) {
    return channelResult(
      "no_recipient",
      "",
      "No email address is associated with this account."
    );
  }

  const host = process.env.SMTP_HOST;
  const port = Number(process.env.SMTP_PORT || 587);
  const user = process.env.SMTP_USER;
  const pass = process.env.SMTP_PASS;
  const from = process.env.SMTP_FROM;

  if (
    !host ||
    !Number.isInteger(port) ||
    !user ||
    !pass ||
    !from
  ) {
    return channelResult(
      "not_configured",
      destination,
      "The email service is not configured on the checkout server."
    );
  }

  try {
    const transporter = nodemailer.createTransport({
      host,
      port,
      secure: port === 465,
      auth: {
        user,
        pass,
      },
      connectionTimeout: 10000,
      greetingTimeout: 10000,
      socketTimeout: 15000,
    });

    const message = buildEmail(order);

    await transporter.sendMail({
      from,
      to: email,
      subject: message.subject,
      text: message.text,
      html: message.html,
    });

    return channelResult(
      "sent",
      destination,
      "The email provider accepted the order confirmation."
    );

  } catch (error) {
    console.error("Order confirmation email failed", {
      orderId: order.id,
      message: String(
        error && error.message
          ? error.message
          : error
      ),
    });

    return channelResult(
      "failed",
      destination,
      "The email provider could not accept the confirmation."
    );
  }
}

// ------------------------------------------------------------
// Send order confirmation SMS
// ------------------------------------------------------------

async function sendOrderSms(order) {
  const phone = String(order.phone || "").trim();

  const destination = maskPhone(phone);
  const to = toPakistanE164(phone);

  if (!to) {
    return channelResult(
      "invalid_phone",
      destination,
      "The checkout phone number is not a valid Pakistan mobile number."
    );
  }

  const accountSid = process.env.TWILIO_ACCOUNT_SID;
  const authToken = process.env.TWILIO_AUTH_TOKEN;
  const from = process.env.TWILIO_FROM;

  if (!accountSid || !authToken || !from) {
    return channelResult(
      "not_configured",
      destination,
      "The SMS service is not configured on the checkout server."
    );
  }

  try {
    const credentials = Buffer.from(
      accountSid + ":" + authToken
    ).toString("base64");

    const endpoint =
      "https://api.twilio.com/2010-04-01/Accounts/" +
      encodeURIComponent(accountSid) +
      "/Messages.json";

    const response = await fetch(endpoint, {
      method: "POST",

      headers: {
        Authorization: "Basic " + credentials,
        "Content-Type": "application/x-www-form-urlencoded",
      },

      body: new URLSearchParams({
        To: to,
        From: from,
        Body: buildSms(order),
      }).toString(),

      signal: AbortSignal.timeout(15000),
    });

    if (!response.ok) {
      const responseText = await response.text();

      throw new Error(
        "SMS provider returned HTTP " +
        response.status +
        ": " +
        responseText.slice(0, 250)
      );
    }

    // Twilio accepting the API request does not prove
    // that the recipient's handset received the SMS.
    return channelResult(
      "sent",
      destination,
      "The SMS provider accepted the order confirmation for sending."
    );

  } catch (error) {
    console.error("Order confirmation SMS failed", {
      orderId: order.id,
      message: String(
        error && error.message
          ? error.message
          : error
      ),
    });

    return channelResult(
      "failed",
      destination,
      "The SMS provider could not accept the confirmation."
    );
  }
}

// ------------------------------------------------------------
// Send email and SMS together
// ------------------------------------------------------------

async function sendOrderNotifications(order, customerEmail) {
  const [email, sms] = await Promise.all([
    sendOrderEmail(order, customerEmail),
    sendOrderSms(order),
  ]);

  return {
    email,
    sms,
  };
}

module.exports = {
  sendOrderNotifications,
};
