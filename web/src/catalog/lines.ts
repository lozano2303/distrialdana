import type { Line } from "./queries";

// Las tres líneas son parte del modelo (05-catalog.dbml): en la URL van en español, sin tildes
const SLUGS: Record<Line["code"], string> = {
  confectionery: "confiteria",
  food: "comida",
  cleaning: "aseo",
};

export const lineSlug = (line: Pick<Line, "code">) => SLUGS[line.code];

export const lineBySlug = (lines: Line[], slug: string) => lines.find((line) => lineSlug(line) === slug);
