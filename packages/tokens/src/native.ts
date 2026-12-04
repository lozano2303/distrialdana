// Los tokens para la app de campo (Expo): colores del modo claro y medidas en números (TD-025).
// En la app, por ahora, solo modo claro (12-ux-ui/design-system.md).
import { toNumbers } from "./px";
import tokens from "./tokens.json";

export const colors = tokens.color.light;
export const space = toNumbers(tokens.space);
export const radius = toNumbers(tokens.radius);

/** Tamaños de letra de la app: nunca menos de 14 px, porque se lee a un brazo de distancia. */
export const fontSize = { small: 14, body: 16, h3: 18, h2: 22, h1: 28 } as const;

/** Los nombres con que la app carga cada peso de Blinker e Inter (expo-font). */
export const fontFamily = {
  heading: "Blinker_700Bold",
  headingHeavy: "Blinker_800ExtraBold",
  button: "Blinker_600SemiBold",
  body: "Inter_400Regular",
  bodyMedium: "Inter_500Medium",
  bodyStrong: "Inter_600SemiBold",
} as const;
