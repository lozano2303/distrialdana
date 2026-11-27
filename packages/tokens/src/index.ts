// Los tokens como constantes, para lo que no puede usar variables CSS (por ejemplo, la futura app de Expo).
import tokens from "./tokens.json";

export type Scheme = "light" | "dark";
export type ColorToken = keyof typeof tokens.color.light;

export const colors = tokens.color;
export const fonts = tokens.font;
export const space = tokens.space;
export const radius = tokens.radius;
