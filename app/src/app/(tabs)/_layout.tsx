// Las pestañas de la app de campo (12-ux-ui/navigation-map.md#app-de-campo). Aquí se valida la sesión y el rol:
// sin sesión va a ingresar; sin el rol de asesor o mercaderista, no ve el catálogo (HU-CAT-004 CA3).
import { Redirect, Tabs } from "expo-router";
import { Bell, BookOpen, Download, User } from "lucide-react-native";
import { StyleSheet, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";

import { useOfflineCatalog } from "../../offline/OfflineCatalog";
import { canUseFieldApp } from "../../session/access";
import { useSession } from "../../session/SessionProvider";
import { ConnectionBanner } from "../../ui/ConnectionBanner";
import { useTabBarOptions } from "../../ui/layout";
import { colors, fontFamily, space, text } from "../../ui/theme";
import { Button, Loading } from "../../ui/ui";

export default function TabsLayout() {
  const { session, logout, retry } = useSession();
  // En horizontal, riel de íconos a la izquierda: ahí sobra ancho y falta alto (12-ux-ui/design-system.md#otros)
  const tabBar = useTabBarOptions();
  const { local, state } = useOfflineCatalog();
  const savedOn = local && (state.status === "ready" || state.status === "interrupted") ? state.updatedAt : null;

  if (session.status === "loading") return <Loading />;
  if (session.status === "anonymous") return <Redirect href="/sign-in" />;
  if (session.status === "offline") {
    return (
      <Message title="Sin conexión" body="No pudimos recuperar tu sesión porque no hay internet.">
        <Button label="Reintentar" onPress={() => void retry()} />
      </Message>
    );
  }
  if (!canUseFieldApp(session.me.roles)) {
    return (
      <Message
        title="Esta app es para asesores y mercaderistas"
        body="Tu cuenta no tiene ese rol. Si crees que es un error, habla con el administrador. Lo demás de la plataforma está en la web."
      >
        <Button label="Cerrar sesión" onPress={() => void logout()} variant="secondary" />
      </Message>
    );
  }

  return (
    <SafeAreaView edges={["top"]} style={styles.page}>
      <ConnectionBanner savedOn={savedOn} />
      <Tabs
        screenOptions={{
          headerShown: false,
          tabBarActiveTintColor: colors.accent,
          tabBarInactiveTintColor: colors["text-muted"],
          tabBarLabelStyle: { fontFamily: fontFamily.bodyMedium, fontSize: 14 },
          ...tabBar,
        }}
      >
        <Tabs.Screen name="catalog" options={{ title: "Catálogo", tabBarIcon: ({ color }) => <BookOpen color={color} /> }} />
        <Tabs.Screen name="downloads" options={{ title: "Descargas", tabBarIcon: ({ color }) => <Download color={color} /> }} />
        <Tabs.Screen name="notices" options={{ title: "Avisos", tabBarIcon: ({ color }) => <Bell color={color} /> }} />
        <Tabs.Screen name="account" options={{ title: "Cuenta", tabBarIcon: ({ color }) => <User color={color} /> }} />
      </Tabs>
    </SafeAreaView>
  );
}

function Message({ title, body, children }: { title: string; body: string; children: React.ReactNode }) {
  return (
    <View style={styles.message}>
      <Text accessibilityRole="header" style={[text.h2, styles.centered]}>
        {title}
      </Text>
      <Text style={[text.body, styles.centered]}>{body}</Text>
      {children}
    </View>
  );
}

const styles = StyleSheet.create({
  page: { flex: 1, backgroundColor: colors.bg },
  message: { flex: 1, alignItems: "center", justifyContent: "center", gap: space["4"], padding: space["6"], backgroundColor: colors.bg },
  centered: { textAlign: "center", maxWidth: 520 },
});
