"use strict";

// Error and text helpers shared by the checkout and administrator endpoints.

const MAX_TEXT_LENGTH = 1000;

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

module.exports = { ApiError, cleanText, sendError };
