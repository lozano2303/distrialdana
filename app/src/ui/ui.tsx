// Los componentes base de la app (12-ux-ui/design-system.md#componentes): un solo botón, un solo campo y un solo
// aviso, con los tokens de la plataforma.
import type { ReactNode } from "react";
import { ActivityIndicator, Pressable, StyleSheet, Text, TextInput, View, type TextInputProps } from "react-native";

import { colors, fontFamily, fontSize, radius, space, text, TOUCH } from "./theme";

export function Screen({ children }: { children: ReactNode }) {
  return <View style={styles.screen}>{children}</View>;
}

interface ButtonProps {
  label: string;
  onPress: () => void;
  variant?: "primary" | "secondary";
  loading?: boolean;
  disabled?: boolean;
}

/** Queda en "cargando" desde el primer toque hasta la respuesta: no se puede presionar dos veces. */
export function Button({ label, onPress, variant = "primary", loading = false, disabled = false }: ButtonProps) {
  const primary = variant === "primary";
  const inactive = disabled || loading;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled: inactive, busy: loading }}
      disabled={inactive}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        primary ? styles.primary : styles.secondary,
        pressed && styles.pressed,
        inactive && styles.inactive,
      ]}
    >
      {loading ? (
        <ActivityIndicator color={primary ? colors["on-accent"] : colors.accent} />
      ) : (
        <Text style={[styles.buttonLabel, { color: primary ? colors["on-accent"] : colors.accent }]}>{label}</Text>
      )}
    </Pressable>
  );
}

interface FieldProps extends TextInputProps {
  label: string;
  error?: string;
}

export function Field({ label, error, ...input }: FieldProps) {
  return (
    <View style={styles.field}>
      <Text style={styles.fieldLabel}>{label}</Text>
      <TextInput
        accessibilityLabel={label}
        placeholderTextColor={colors["text-muted"]}
        style={[styles.input, error ? styles.inputError : null]}
        {...input}
      />
      {error ? <Text style={styles.error}>{error}</Text> : null}
    </View>
  );
}

/** Un aviso dentro de la pantalla: error, advertencia o información. */
export function Notice({ tone = "info", children }: { tone?: "info" | "warning" | "error"; children: ReactNode }) {
  const palette = {
    info: [colors["info-bg"], colors.info],
    warning: [colors["warning-bg"], colors.warning],
    error: [colors["error-bg"], colors.error],
  }[tone];
  return (
    <View accessibilityRole={tone === "error" ? "alert" : "summary"} style={[styles.notice, { backgroundColor: palette[0] }]}>
      <Text style={[text.body, { color: palette[1] }]}>{children}</Text>
    </View>
  );
}

export function Loading() {
  return (
    <View style={styles.center}>
      <ActivityIndicator accessibilityLabel="Cargando" color={colors.accent} size="large" />
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg, padding: space["4"], gap: space["4"] },
  center: { flex: 1, alignItems: "center", justifyContent: "center", padding: space["6"] },
  button: {
    minHeight: TOUCH,
    paddingHorizontal: space["6"],
    borderRadius: radius.md,
    alignItems: "center",
    justifyContent: "center",
  },
  primary: { backgroundColor: colors.accent },
  secondary: { borderWidth: 2, borderColor: colors.accent, backgroundColor: "transparent" },
  pressed: { opacity: 0.85 },
  inactive: { opacity: 0.6 },
  buttonLabel: { fontFamily: fontFamily.button, fontSize: fontSize.body },
  field: { gap: space["1"] },
  fieldLabel: { fontFamily: fontFamily.bodyMedium, fontSize: fontSize.small, color: colors.text },
  input: {
    minHeight: TOUCH,
    borderWidth: 1,
    borderColor: colors["border-control"],
    borderRadius: radius.md,
    paddingHorizontal: space["3"],
    backgroundColor: colors.surface,
    fontFamily: fontFamily.body,
    fontSize: fontSize.body,
    color: colors.text,
  },
  inputError: { borderColor: colors.error },
  error: { fontFamily: fontFamily.body, fontSize: fontSize.small, color: colors.error },
  notice: { borderRadius: radius.md, padding: space["3"] },
});
