// La raíz de la app: fuentes, datos, el catálogo descargado y la sesión. Las pestañas validan la sesión y el rol en (tabs)/_layout.tsx.
import { Blinker_600SemiBold, Blinker_700Bold, Blinker_800ExtraBold } from "@expo-google-fonts/blinker";
import { Inter_400Regular, Inter_500Medium, Inter_600SemiBold } from "@expo-google-fonts/inter";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useFonts } from "expo-font";
import { Stack } from "expo-router";
import { StatusBar } from "expo-status-bar";
import { useState } from "react";

import { OfflineCatalogProvider } from "../offline/OfflineCatalog";
import { SessionProvider } from "../session/SessionProvider";
import { Loading } from "../ui/ui";

export default function RootLayout() {
  const [fontsLoaded] = useFonts({
    Blinker_600SemiBold,
    Blinker_700Bold,
    Blinker_800ExtraBold,
    Inter_400Regular,
    Inter_500Medium,
    Inter_600SemiBold,
  });
  // Un 401 o un 404 no se reintenta; sin red sí, una vez
  const [queryClient] = useState(() => new QueryClient({ defaultOptions: { queries: { retry: 1 } } }));

  if (!fontsLoaded) return <Loading />;
  return (
    <QueryClientProvider client={queryClient}>
      <OfflineCatalogProvider>
        <SessionProvider>
          <StatusBar style="dark" />
          <Stack screenOptions={{ headerShown: false }} />
        </SessionProvider>
      </OfflineCatalogProvider>
    </QueryClientProvider>
  );
}
