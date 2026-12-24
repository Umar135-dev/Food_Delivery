"use strict";

const { FieldValue } = require("firebase-admin/firestore");
const { ApiError, cleanText } = require("../apiErrors");
const { recordAudit } = require("./audit");
const { handle, invalid, readBody } = require("./requests");

// A category is the text in each menu document's `category` field; the app builds
// its chips from that. system/menuCategories only remembers categories that have no
// items yet, and which ones are closed to new items.

// ---- Mirrors data/MenuCategories.kt in the Android app. Change both together. ----
const DRINKS = "Drinks";
const FOOD = "Food";
const DRINK_IDS = new Set(["coca_cola", "mirinda", "pepsi"]);
const ALIASES = new Map([
  ["drink", DRINKS],
  ["beverage", DRINKS],
  ["beverages", DRINKS],
  ["burger", "Burgers"],
  ["sandwich", "Sandwiches"],
]);
const NAME_HINTS = [
  ["burger", "Burgers"],
  ["sandwich", "Sandwiches"],
  ["fries", "Fries"],
  ["pizza", "Pizza"],
];

/** The category under which the app shows a menu item. */
function resolveCategory(id, name, rawCategory) {
  const raw = String(rawCategory || "").trim().toLowerCase();

  if (DRINK_IDS.has(id.toLowerCase())) return DRINKS;
  if (raw === "" || raw === "food") {
    const lowerName = String(name || "").toLowerCase();
    const hint = NAME_HINTS.find(([word]) => lowerName.includes(word));
    return hint ? hint[1] : FOOD;
  }

  return (
    ALIASES.get(raw) ||
    raw
      .split(/\s+/)
      .map((word) => word.charAt(0).toUpperCase() + word.slice(1))
      .join(" ")
  );
}
// ----------------------------------------------------------------------------------

// Items land in these by the app's own rules, so they cannot be renamed.
const BUILT_IN = new Set([DRINKS, FOOD]);
const MAX_RENAMED_ITEMS = 400; // A Firestore transaction allows 500 writes.

const registryRef = (db) => db.collection("system").doc("menuCategories");

const categoryOf = (doc) =>
  resolveCategory(doc.id, doc.get("name"), doc.get("category"));

/** Validates a category name and returns it exactly as the app will show it. */
function readCategoryName(value) {
  const name = resolveCategory("", "", cleanText(value, "Category", 40, true));

  if (name === "All") throw invalid('"All" is reserved by the app.');
  if (!/^[\p{L}\p{N}][\p{L}\p{M}\p{N} &'()+.,-]*$/u.test(name)) {
    throw invalid("The category name contains unsupported characters.");
  }
  return name;
}

/** Whole menu and category list, read inside a transaction. */
async function readCatalog(db, transaction) {
  const [menu, registry] = await Promise.all([
    transaction.get(db.collection("menu")),
    transaction.get(registryRef(db)),
  ]);
  const saved = registry.get("categories");

  return {
    menuDocs: menu.docs,
    registered: Array.isArray(saved) ? saved : [],
  };
}

function listCategories({ menuDocs, registered }) {
  const byName = new Map();
  const add = (name, active = true) => {
    if (!byName.has(name)) {
      byName.set(name, { name, active, itemCount: 0, archivedItemCount: 0 });
    }
    return byName.get(name);
  };

  registered.forEach(({ name, active }) => add(name, active));
  menuDocs.forEach((doc) => {
    const category = add(categoryOf(doc));
    if (doc.get("archived") === true) category.archivedItemCount += 1;
    else category.itemCount += 1;
  });

  return [...byName.values()].sort((a, b) => a.name.localeCompare(b.name));
}

/** Checks that a menu item may be placed in this category. */
function assertUsableCategory(catalog, name) {
  const category = listCategories(catalog).find((entry) => entry.name === name);

  if (!category) {
    throw invalid(`The category "${name}" does not exist. Create it first.`);
  }
  if (!category.active) {
    throw new ApiError(
      409,
      "failed-precondition",
      `The category "${name}" is inactive.`
    );
  }
}

function findCategory(catalog, name) {
  const category = listCategories(catalog).find((entry) => entry.name === name);
  if (!category) {
    throw new ApiError(404, "not-found", "The category does not exist.");
  }
  return category;
}

function saveRegistry(db, transaction, categories) {
  transaction.set(registryRef(db), {
    categories,
    updatedAt: FieldValue.serverTimestamp(),
  });
}

function addCategoryRoutes(router, db) {
  router.get("/categories", handle("list categories", async () => ({
    categories: listCategories(
      await db.runTransaction((tx) => readCatalog(db, tx), { readOnly: true })
    ),
  })));

  router.post("/categories", handle("create category", async (req) => {
    const name = readCategoryName(readBody(req, ["name"]).name);

    return db.runTransaction(async (tx) => {
      const catalog = await readCatalog(db, tx);

      if (listCategories(catalog).some((entry) => entry.name === name)) {
        throw new ApiError(409, "already-exists", `The category "${name}" already exists.`);
      }

      saveRegistry(db, tx, [...catalog.registered, { name, active: true }]);
      recordAudit(db, tx, req, {
        action: "category.create",
        resourceType: "category",
        resourceId: name,
        changes: { name: { from: null, to: name } },
      });

      return { category: { name, active: true, itemCount: 0, archivedItemCount: 0 } };
    });
  }, 201));

  router.patch("/categories/:name", handle("update category", async (req) => {
    const oldName = readCategoryName(req.params.name);
    const body = readBody(req, ["name", "active"]);
    const newName = "name" in body ? readCategoryName(body.name) : oldName;

    if ("active" in body && typeof body.active !== "boolean") {
      throw invalid("active must be true or false.");
    }

    return db.runTransaction(async (tx) => {
      const catalog = await readCatalog(db, tx);
      const category = findCategory(catalog, oldName);
      const active = "active" in body ? body.active : category.active;
      const changes = {};
      let renamed = [];

      if (newName !== oldName) {
        if (BUILT_IN.has(oldName) || BUILT_IN.has(newName)) {
          throw new ApiError(
            409,
            "failed-precondition",
            `"${DRINKS}" and "${FOOD}" are built into the app and cannot be used in a rename.`
          );
        }
        if (listCategories(catalog).some((entry) => entry.name === newName)) {
          throw new ApiError(409, "already-exists", `The category "${newName}" already exists.`);
        }

        renamed = catalog.menuDocs.filter((doc) => categoryOf(doc) === oldName);
        if (renamed.length > MAX_RENAMED_ITEMS) {
          throw new ApiError(
            409,
            "failed-precondition",
            "This category has too many items to rename at once."
          );
        }
        changes.name = { from: oldName, to: newName };
        changes.movedItems = renamed.length;
      }
      if (active !== category.active) {
        changes.active = { from: category.active, to: active };
      }

      if (Object.keys(changes).length > 0) {
        renamed.forEach((doc) => tx.update(doc.ref, {
          category: newName,
          updatedAt: FieldValue.serverTimestamp(),
        }));
        saveRegistry(db, tx, [
          ...catalog.registered.filter((entry) => entry.name !== oldName),
          { name: newName, active },
        ]);
        recordAudit(db, tx, req, {
          action: "category.update",
          resourceType: "category",
          resourceId: oldName,
          changes,
        });
      }

      return { category: { ...category, name: newName, active } };
    });
  }));

  router.delete("/categories/:name", handle("delete category", async (req) => {
    const name = readCategoryName(req.params.name);

    return db.runTransaction(async (tx) => {
      const catalog = await readCatalog(db, tx);
      const { itemCount, archivedItemCount } = findCategory(catalog, name);

      if (itemCount + archivedItemCount > 0) {
        throw new ApiError(
          409,
          "failed-precondition",
          `"${name}" still has ${itemCount} active and ${archivedItemCount} archived item(s). Move them to another category first.`
        );
      }

      saveRegistry(db, tx, catalog.registered.filter((entry) => entry.name !== name));
      recordAudit(db, tx, req, {
        action: "category.delete",
        resourceType: "category",
        resourceId: name,
        changes: { name: { from: name, to: null } },
      });

      return { deleted: true };
    });
  }));
}

module.exports = {
  addCategoryRoutes,
  assertUsableCategory,
  categoryOf,
  readCatalog,
  readCategoryName,
  resolveCategory,
};
