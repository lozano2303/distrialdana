// El tema de la app sale de @distrialdana/tokens: los mismos colores que la web, en el modo claro (TD-025).
import { colors, fontFamily, fontSize, radius, space } from "@distrialdana/tokens/native";
import { StyleSheet } from "react-native";

export { colors, fontFamily, fontSize, radius, space };

/** Alto mínimo de lo que se toca: 48 px, cómodo con el dedo en la tablet (WCAG 2.2, 2.5.8). */
export const TOUCH = 48;

export const text = StyleSheet.create({
  h1: { fontFamily: fontFamily.heading, fontSize: fontSize.h1, color: colors.text },
  h2: { fontFamily: fontFamily.heading, fontSize: fontSize.h2, color: colors.text },
  h3: { fontFamily: fontFamily.button, fontSize: fontSize.h3, color: colors.text },
  body: { fontFamily: fontFamily.body, fontSize: fontSize.body, color: colors.text, lineHeight: 24 },
  small: { fontFamily: fontFamily.body, fontSize: fontSize.small, color: colors["text-muted"], lineHeight: 20 },
});
