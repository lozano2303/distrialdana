// Ingresar con correo y contraseña (HU-SEC-002). Entrar con Google llega después.
import { Redirect } from "expo-router";
import { useState } from "react";
import { Image, KeyboardAvoidingView, Platform, StyleSheet, Text, View } from "react-native";

import { messageOf, problemOf } from "../api/api";
import { useSession } from "../session/SessionProvider";
import { colors, radius, space, text } from "../ui/theme";
import { Button, Field, Notice } from "../ui/ui";

export default function SignInScreen() {
  const { session, login } = useSession();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [errors, setErrors] = useState<{ email?: string; password?: string }>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [sending, setSending] = useState(false);

  if (session.status === "authenticated") return <Redirect href="/" />;

  const submit = async () => {
    const missing = {
      email: email.trim() ? undefined : "Escribe tu correo",
      password: password ? undefined : "Escribe tu contraseña",
    };
    setErrors(missing);
    setFailure(null);
    if (missing.email || missing.password) return;
    setSending(true);
    try {
      await login(email.trim(), password);
    } catch (error) {
      // 401, 423 y 429 ya traen el texto para la persona (12-ux-ui/interaction-patterns.md#errores-de-la-api)
      setFailure(messageOf(problemOf(error)));
      setSending(false);
    }
  };

  return (
    <KeyboardAvoidingView behavior={Platform.OS === "ios" ? "padding" : undefined} style={styles.page}>
      <View style={styles.card}>
        <Image
          accessibilityIgnoresInvertColors
          accessibilityLabel="Distrialdana"
          accessibilityRole="image"
          resizeMode="contain"
          source={require("../../assets/logo.png")}
          style={styles.logo}
        />
        <Text accessibilityRole="header" style={text.h1}>
          Ingresar
        </Text>
        <Text style={text.small}>El catálogo para asesores y mercaderistas.</Text>
        {failure ? <Notice tone="error">{failure}</Notice> : null}
        <Field
          autoCapitalize="none"
          autoComplete="email"
          error={errors.email}
          inputMode="email"
          label="Correo"
          onChangeText={setEmail}
          value={email}
        />
        <Field
          autoComplete="password"
          error={errors.password}
          label="Contraseña"
          onChangeText={setPassword}
          onSubmitEditing={() => void submit()}
          secureTextEntry
          value={password}
        />
        <Button label="Ingresar" loading={sending} onPress={() => void submit()} />
      </View>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  page: { flex: 1, backgroundColor: colors.bg, alignItems: "center", justifyContent: "center", padding: space["4"] },
  card: {
    width: "100%",
    maxWidth: 420,
    gap: space["4"],
    padding: space["6"],
    borderRadius: radius.lg,
    backgroundColor: colors.surface,
  },
  logo: { width: "100%", maxWidth: 280, height: undefined, aspectRatio: 900 / 135 },
});
