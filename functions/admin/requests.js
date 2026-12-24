"use strict";

const { ApiError, sendError } = require("../apiErrors");

function invalid(message) {
  return new ApiError(400, "invalid-argument", message);
}

/** Runs an administrator operation and sends its result or a safe error. */
function handle(operation, action, successStatus = 200) {
  return async (req, res) => {
    try {
      const result = await action(req);
      return res.status(successStatus).json(result);
    } catch (error) {
      return sendError(res, error, `admin ${operation}`);
    }
  };
}

/** The JSON body, refused if it is empty or holds any field not listed. */
function readBody(req, allowedFields) {
  const body = req.body;

  if (!body || typeof body !== "object" || Array.isArray(body)) {
    throw invalid("The request body must be a JSON object.");
  }

  const fields = Object.keys(body);
  const unknown = fields.filter((field) => !allowedFields.includes(field));

  if (unknown.length > 0) {
    throw invalid(`Unsupported field: ${unknown[0].slice(0, 50)}.`);
  }
  if (fields.length === 0) {
    throw invalid(`Provide at least one of: ${allowedFields.join(", ")}.`);
  }

  return body;
}

/** A Firestore document ID taken from the URL. */
function readId(value, label) {
  if (
    typeof value !== "string" ||
    !value.trim() ||
    value.length > 150 ||
    value.includes("/") ||
    /^\.\.?$|^__.*__$/.test(value)
  ) {
    throw invalid(`The ${label} ID is invalid.`);
  }
  return value;
}

function readLimit(value) {
  if (value === undefined) return 25;

  const limit = Number(value);
  if (!Number.isInteger(limit) || limit < 1 || limit > 50) {
    throw invalid("limit must be a whole number from 1 to 50.");
  }
  return limit;
}

const toMillis = (value) =>
  value && typeof value.toMillis === "function" ? value.toMillis() : null;

module.exports = { handle, invalid, readBody, readId, readLimit, toMillis };
