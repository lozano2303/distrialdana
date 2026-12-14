// Genera los tipos de la API desde los contratos de distrialdana-docs (07-api/contracts). Los tipos quedan en el
// repositorio: si un contrato cambia y el front no se ajusta, el front no compila.
//
// Dónde están los docs: DISTRIALDANA_DOCS, o la carpeta vecina ../distrialdana-docs.
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

import openapiTS, { astToString } from "openapi-typescript";

const here = dirname(fileURLToPath(import.meta.url));
const repo = resolve(here, "../../..");
const docs = process.env.DISTRIALDANA_DOCS ?? resolve(repo, "../distrialdana-docs");
const contracts = join(docs, "07-api/contracts");

// Los módulos que ya tienen pantallas en la web. Se agregan aquí a medida que llegan.
const modules = {
  security: "01-security.yaml",
  notifications: "03-notifications.yaml",
  locations: "04-locations.yaml",
  catalog: "05-catalog.yaml",
  files: "02-storage.yaml",
  customers: "06-customers.yaml",
  erp: "11-erp-integration.yaml",
  quotes: "07-quotes.yaml",
};

if (!existsSync(contracts)) {
  console.error(`No encuentro los contratos en ${contracts}. Clona distrialdana-docs al lado o define DISTRIALDANA_DOCS.`);
  process.exit(1);
}

const out = join(here, "../src/generated");
mkdirSync(out, { recursive: true });
for (const [name, file] of Object.entries(modules)) {
  const ast = await openapiTS(pathToFileURL(join(contracts, file)));
  const header = `// Generado desde distrialdana-docs/07-api/contracts/${file} con scripts/generate.mjs. No editar a mano.\n\n`;
  writeFileSync(join(out, `${name}.ts`), header + astToString(ast));
  console.log(`src/generated/${name}.ts listo`);
}
