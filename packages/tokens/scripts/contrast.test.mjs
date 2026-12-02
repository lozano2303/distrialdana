// Los contrastes que pide 12-ux-ui/design-system.md, calculados con la fórmula de WCAG 2.1.
// Si alguien cambia un color y rompe AA, esta prueba falla.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { toCss } from "./build-css.mjs";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const tokens = JSON.parse(readFileSync(join(root, "src/tokens.json"), "utf8"));

function luminance(hex) {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255);
  const lin = (c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4);
  return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
}

export function contrast(a, b) {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
}

const TEXT = 4.5;
const UI = 3;

const pairs = [
  ["text", "surface", TEXT],
  ["text", "bg", TEXT],
  ["text-soft", "surface", TEXT],
  ["text-muted", "surface", TEXT],
  ["accent", "surface", TEXT],
  ["accent", "bg", TEXT],
  ["on-accent", "accent", TEXT],
  ["accent-strong", "surface", TEXT],
  ["accent-strong", "accent-pale", TEXT],
  ["accent", "accent-pale", TEXT],
  ["text", "accent-pale", TEXT],
  ["error", "surface", TEXT],
  ["warning", "surface", TEXT],
  ["info", "surface", TEXT],
  ["error", "error-bg", TEXT],
  ["border-control", "surface", UI],
  ["focus", "surface", UI],
  ["focus", "bg", UI],
];

for (const scheme of ["light", "dark"]) {
  const c = tokens.color[scheme];
  for (const [fg, bg, min] of pairs) {
    test(`${scheme}: ${fg} sobre ${bg} llega a ${min}:1`, () => {
      const ratio = contrast(c[fg], c[bg]);
      assert.ok(ratio >= min, `${c[fg]} sobre ${c[bg]} da ${ratio.toFixed(2)}:1`);
    });
  }
}

test("el CSS trae los dos modos y nunca un color sin token", () => {
  const css = toCss(tokens);
  assert.match(css, /--color-accent: #44693d;/);
  assert.match(css, /:root\[data-theme="dark"\]/);
  assert.match(css, /prefers-color-scheme: dark/);
});

test("src/tokens.css está al día con tokens.json", () => {
  // Sin importar el salto de línea: en Windows git lo deja en CRLF y desde WSL se genera en LF
  const lf = (text) => text.replace(/\r\n/g, "\n");
  const current = readFileSync(join(root, "src/tokens.css"), "utf8");
  assert.equal(lf(current), lf(toCss(tokens)), "Corre: pnpm --filter @distrialdana/tokens build");
});
