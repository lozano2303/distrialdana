// Cuenta: quién está usando la tablet y cerrar sesión. Cambiar los datos o la contraseña se hace en la web.
import { StyleSheet, Text, View } from "react-native";

import { MERCHANDISER, SALES_ADVISOR } from "../../session/access";
import { useSession } from "../../session/SessionProvider";
import { colors, radius, space, text } from "../../ui/theme";
import { Button, Screen } from "../../ui/ui";

/** El nombre de cada rol como lo dice la empresa (01-context/glossary.md). */
const ROLE_NAMES: Record<string, string> = {
  [SALES_ADVISOR]: "Asesor comercial",
  [MERCHANDISER]: "Mercaderista",
};

export default function AccountScreen() {
  const { session, logout } = useSession();
  if (session.status !== "authenticated") return null;
  const { me } = session;
  const roles = me.roles.map((role) => ROLE_NAMES[role]).filter(Boolean);

  return (
    <Screen>
      <Text accessibilityRole="header" style={text.h1}>
        Cuenta
      </Text>
      <View style={styles.card}>
        <Text style={text.h2}>{[me.firstName, me.lastName].filter(Boolean).join(" ")}</Text>
        <Text style={text.small}>{me.email}</Text>
        {roles.map((role) => (
          <Text key={role} style={text.body}>
            {role}
          </Text>
        ))}
      </View>
      <Text style={text.small}>Para cambiar tus datos o tu contraseña, entra a la web.</Text>
      <Button label="Cerrar sesión" onPress={() => void logout()} variant="secondary" />
    </Screen>
  );
}

const styles = StyleSheet.create({
  card: { gap: space["2"], padding: space["4"], borderRadius: radius.lg, backgroundColor: colors.surface },
});
