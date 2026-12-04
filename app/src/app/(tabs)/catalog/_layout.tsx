import { Stack } from "expo-router";

import { colors, fontFamily } from "../../../ui/theme";

/** El catálogo es una pila: aliados → aliado → producto, y buscar. "Atrás" siempre vuelve a donde se estaba. */
export default function CatalogLayout() {
  return (
    <Stack
      screenOptions={{
        headerTintColor: colors.accent,
        headerTitleStyle: { fontFamily: fontFamily.heading, color: colors.text },
        contentStyle: { backgroundColor: colors.bg },
      }}
    >
      <Stack.Screen name="index" options={{ title: "Catálogo" }} />
      <Stack.Screen name="search" options={{ title: "Buscar" }} />
      <Stack.Screen name="partner/[partnerId]" options={{ title: "Aliado" }} />
      <Stack.Screen name="product/[slug]" options={{ title: "Producto" }} />
    </Stack>
  );
}
