"use strict";

const crypto = require("node:crypto");
const { FieldValue } = require("firebase-admin/firestore");
const { ApiError, cleanText } = require("../apiErrors");
const { isAmount, readPriceCents } = require("../pricing");
const { diff, recordAudit } = require("./audit");
const {
  assertUsableCategory, categoryOf, readCatalog, readCategoryName,
} = require("./categories");
const { handle, invalid, readBody, readId } = require("./requests");

const MAX_PRICE = 1000000; // Rupees.

function readImageUrl(value) {
  const text = cleanText(value, "Image URL", 2048);
  if (text === "") return ""; // The app then shows its bundled image or placeholder.

  const url = URL.canParse(text) ? new URL(text) : null;
  if (!url || url.protocol !== "https:" || url.username || url.password) {
    throw invalid("The image URL must be a full https:// address.");
  }
  return url.href;
}

/** One validator per editable field. Any other field is refused. */
const FIELDS = {
  name: (value) => {
    const name = cleanText(value, "Name", 100, true).replace(/\s+/g, " ");
    if (!nameKey(name)) throw invalid("Name must contain letters or numbers.");
    return name;
  },
  subtitle: (value) => cleanText(value, "Subtitle", 150),
  description: (value) => cleanText(value, "Description", 1000),
  price: (value) => {
    if (!isAmount(value, MAX_PRICE) || value === 0) {
      throw invalid(
        `Price must be a number of rupees above 0 and up to ${MAX_PRICE}, with at most two decimals.`
      );
    }
    return value;
  },
  category: readCategoryName,
  imageUrl: readImageUrl,
  available: (value) => {
    if (typeof value !== "boolean") throw invalid("available must be true or false.");
    return value;
  },
  maxQuantity: (value) => {
    if (!Number.isInteger(value) || value < 1 || value > 999) {
      throw invalid("maxQuantity must be a whole number from 1 to 999.");
    }
    return value;
  },
};

function readFields(req) {
  const body = readBody(req, Object.keys(FIELDS));
  return Object.fromEntries(
    Object.entries(body).map(([field, value]) => [field, FIELDS[field](value)])
  );
}

/** Same key means the same dish: ignores case, spacing and punctuation. */
function nameKey(name) {
  return String(name || "")
    .normalize("NFKC")
    .toLowerCase()
    .replace(/[^\p{L}\p{M}\p{N}]+/gu, " ")
    .trim();
}

/** Readable ID like the existing ones (coca_cola). Also stops simultaneous duplicates. */
function idFor(name) {
  const key = nameKey(name);
  if (/^[a-z0-9 ]+$/.test(key)) return key.replace(/ /g, "_");

  const hash = crypto.createHash("sha256").update(key).digest("hex");
  return `item_${hash.slice(0, 16)}`;
}

function assertNameIsFree(menuDocs, name, ownId) {
  const key = nameKey(name);
  const existing = menuDocs.find(
    (doc) => doc.id !== ownId && nameKey(doc.get("name")) === key
  );

  if (existing) {
    const archived = existing.get("archived") === true;
    throw new ApiError(
      409,
      "already-exists",
      `"${existing.get("name")}" is already on the menu (ID ${existing.id}).` +
        (archived ? " It is archived and can be restored." : "")
    );
  }
}

function priceOrNull(doc) {
  try {
    return readPriceCents(doc.data(), doc.id) / 100;
  } catch {
    return null; // Needs correcting; checkout refuses it.
  }
}

function toItem(doc) {
  const text = (field) => String(doc.get(field) || "");

  return {
    id: doc.id,
    name: text("name"),
    subtitle: text("subtitle"),
    description: text("description"),
    price: priceOrNull(doc),
    category: categoryOf(doc),
    imageUrl: text("imageUrl"),
    available: doc.get("available") === true,
    archived: doc.get("archived") === true,
    maxQuantity: doc.get("maxQuantity") ?? null,
  };
}

function addMenuRoutes(router, db) {
  const menu = db.collection("menu");

  async function readItem(tx, id) {
    const doc = await tx.get(menu.doc(id));
    if (!doc.exists) {
      throw new ApiError(404, "not-found", "The menu item does not exist.");
    }
    return doc;
  }

  /** Saves changed fields with their audit record. Does nothing if nothing changed. */
  function saveItem(tx, req, doc, action, fields) {
    const changes = diff(doc.data(), fields);

    if (Object.keys(changes).length > 0) {
      tx.update(doc.ref, { ...fields, updatedAt: FieldValue.serverTimestamp() });
      recordAudit(db, tx, req, {
        action, resourceType: "menu", resourceId: doc.id, changes,
      });
    }
  }

  const itemResult = async (id) => ({ item: toItem(await menu.doc(id).get()) });

  router.get("/menu", handle("list menu", async () => {
    const { docs } = await menu.get();
    return {
      items: docs.map(toItem).sort((a, b) => a.name.localeCompare(b.name)),
    };
  }));

  router.get("/menu/:id", handle("read menu item", async (req) => {
    const doc = await menu.doc(readId(req.params.id, "menu item")).get();
    if (!doc.exists) {
      throw new ApiError(404, "not-found", "The menu item does not exist.");
    }
    return { item: toItem(doc) };
  }));

  router.post("/menu", handle("create menu item", async (req) => {
    const fields = readFields(req);

    for (const required of ["name", "price", "category"]) {
      if (!(required in fields)) throw invalid(`${required} is required.`);
    }

    const item = {
      subtitle: "",
      description: "",
      imageUrl: "",
      available: false, // Hidden from ordering until switched on.
      ...fields,
    };
    const id = idFor(item.name);

    await db.runTransaction(async (tx) => {
      const catalog = await readCatalog(db, tx);
      assertNameIsFree(catalog.menuDocs, item.name);
      if (catalog.menuDocs.some((doc) => doc.id === id)) {
        throw new ApiError(409, "already-exists", `A menu item with ID ${id} already exists.`);
      }
      assertUsableCategory(catalog, item.category);

      tx.create(menu.doc(id), {
        ...item,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });
      recordAudit(db, tx, req, {
        action: "menu.create",
        resourceType: "menu",
        resourceId: id,
        changes: diff({}, item),
      });
    });

    return itemResult(id);
  }, 201));

  router.patch("/menu/:id", handle("update menu item", async (req) => {
    const id = readId(req.params.id, "menu item");
    const fields = readFields(req);

    await db.runTransaction(async (tx) => {
      const doc = await readItem(tx, id);

      if (doc.get("archived") === true) {
        throw new ApiError(
          409, "failed-precondition", "This item is archived. Restore it before editing."
        );
      }

      const newName = "name" in fields && nameKey(fields.name) !== nameKey(doc.get("name"));
      const newCategory = "category" in fields && fields.category !== categoryOf(doc);

      if (newName || newCategory) {
        const catalog = await readCatalog(db, tx);
        if (newName) assertNameIsFree(catalog.menuDocs, fields.name, id);
        if (newCategory) assertUsableCategory(catalog, fields.category);
      }

      // Never put an item on sale that checkout would refuse for its price.
      if (
        fields.available === true &&
        readPriceCents({ ...doc.data(), ...fields }, id) === 0
      ) {
        throw new ApiError(
          412, "failed-precondition", "Set a price before making this item available."
        );
      }

      saveItem(tx, req, doc, "menu.update", fields);
    });

    return itemResult(id);
  }));

  // Archives instead of erasing, so old orders and reordering keep a valid reference.
  router.delete("/menu/:id", handle("archive menu item", async (req) => {
    const id = readId(req.params.id, "menu item");

    await db.runTransaction(async (tx) => {
      saveItem(tx, req, await readItem(tx, id), "menu.archive", {
        archived: true,
        available: false,
      });
    });

    return itemResult(id);
  }));

  // Comes back unavailable, so it can be checked before it is sold again.
  router.post("/menu/:id/restore", handle("restore menu item", async (req) => {
    const id = readId(req.params.id, "menu item");

    await db.runTransaction(async (tx) => {
      const doc = await readItem(tx, id);
      if (doc.get("archived") === true) {
        saveItem(tx, req, doc, "menu.restore", { archived: false });
      }
    });

    return itemResult(id);
  }));
}

module.exports = { addMenuRoutes };
