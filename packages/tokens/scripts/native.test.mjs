// React Native no entiende "4px": los espacios y los radios pasan a números (12-ux-ui/design-system.md, TD-025).
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { px, toNumbers } from "../src/px.ts";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const tokens = JSON.parse(readFileSync(join(root, "src/tokens.json"), "utf8"));

test("px convierte un valor en píxeles a número", () => {
  assert.equal(px("4px"), 4);
  assert.equal(px("999px"), 999);
});

test("px no acepta unidades que React Native no puede usar", () => {
  assert.throws(() => px("1rem"), /px/);
  assert.throws(() => px("clamp(1rem, 2vw, 3rem)"), /px/);
});

test("todos los espacios y radios del JSON pasan a números", () => {
  const space = toNumbers(tokens.space);
  const radius = toNumbers(tokens.radius);
  assert.equal(space["4"], 16);
  assert.equal(radius.pill, 999);
  for (const value of [...Object.values(space), ...Object.values(radius)]) {
    assert.equal(typeof value, "number");
  }
});
