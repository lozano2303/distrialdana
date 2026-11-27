// Genera src/tokens.css (va en el repo) desde src/tokens.json: variables en :root, y el modo oscuro por preferencia del sistema
// o por data-theme="dark". La web importa @distrialdana/tokens/tokens.css.
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const tokens = JSON.parse(readFileSync(join(root, "src/tokens.json"), "utf8"));

export function toCss(t) {
  const colors = (scheme) => Object.entries(t.color[scheme]).map(([k, v]) => `  --color-${k}: ${v};`).join("\n");
  const group = (prefix, values) => Object.entries(values).map(([k, v]) => `  --${prefix}-${k}: ${v};`).join("\n");
  const base = [
    colors("light"),
    group("font", t.font),
    group("space", t.space),
    group("radius", t.radius),
    group("shadow", t.shadow),
    `  --content-max: ${t["content-max"]};`,
    "  color-scheme: light;",
  ].join("\n");
  const dark = `${colors("dark")}\n  color-scheme: dark;`;
  return `/* Generado desde src/tokens.json con scripts/build-css.mjs. No editar a mano. */
:root {
${base}
}

@media (prefers-color-scheme: dark) {
  :root:not([data-theme="light"]) {
${dark.replace(/^/gm, "  ")}
  }
}

:root[data-theme="dark"] {
${dark}
}
`;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  writeFileSync(join(root, "src/tokens.css"), toCss(tokens));
  console.log("src/tokens.css listo");
}
