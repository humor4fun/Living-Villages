// Canonical serial default: preserve import order and one-process mock/cache behavior.
import inventory from "./inventory.json" with {type: "json"};
const seen = new Set();
for (const row of inventory) {
  if (!/^tests\/[a-z0-9-]+\.test\.js$/.test(row.path) || seen.has(row.path) ||
      !Number.isInteger(row.weight) || row.weight < 1 || row.weight > 4) {
    throw new Error("Invalid or duplicate canonical test inventory row");
  }
  seen.add(row.path);
}
if (!seen.size) throw new Error("Empty canonical test inventory");
for (const {path} of inventory) await import(new URL("../" + path, import.meta.url));
