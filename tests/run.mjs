// Opt in before importing any canonical test modules. Zero arguments stay portable.
if (process.argv.length > 2) {
  const {dispatch} = await import('../tools/test-runner/npm-isolated.mjs');
  process.exitCode = await dispatch(process.argv.slice(2));
} else {
// Canonical serial default: preserve import order and one-process mock/cache behavior.
const {default: inventory} = await import("./inventory.json", {with: {type: "json"}});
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
}
