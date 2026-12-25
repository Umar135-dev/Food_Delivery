"use strict";

const express = require("express");
const { addAuditRoutes } = require("./audit");
const { addCategoryRoutes } = require("./categories");
const { addImageRoutes } = require("./images");
const { addMenuRoutes } = require("./menu");
const { addOrderRoutes } = require("./orders");
const { addPricingRoutes } = require("./pricing");

/**
 * Administrator operations. index.js mounts this behind requireAdmin, which sets
 * req.admin to the verified token.
 */
function createAdminRouter(db) {
  const router = express.Router();

  router.use((req, res, next) => {
    // Refuse to run if this router is ever mounted without the admin check.
    if (!req.admin || req.admin.admin !== true) {
      return next(new Error("The admin router needs requireAdmin."));
    }
    // Responses can hold customer details.
    res.set("Cache-Control", "no-store");
    return next();
  });

  addMenuRoutes(router, db);
  addImageRoutes(router, db);
  addCategoryRoutes(router, db);
  addOrderRoutes(router, db);
  addPricingRoutes(router, db);
  addAuditRoutes(router, db);

  return router;
}

module.exports = { createAdminRouter };
