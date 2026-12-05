import NetInfo from "@react-native-community/netinfo";
import { WifiOff } from "lucide-react-native";
import { useEffect, useState } from "react";
import { StyleSheet, Text, View } from "react-native";

import { shortDateTime } from "../offline/dates";
import { colors, space, text } from "./theme";

/** Si el dispositivo tiene internet. Mientras no se sabe, se supone que sí, para no asustar con un aviso falso. */
export function useOnline(): boolean {
  const [online, setOnline] = useState(true);
  useEffect(
    () => NetInfo.addEventListener((state) => setOnline(state.isConnected !== false && state.isInternetReachable !== false)),
    [],
  );
  return online;
}

/**
 * Banner fijo sin conexión (12-ux-ui/interaction-patterns.md#sin-internet-app-de-campo). Con el catálogo descargado
 * ({@code savedOn}), dice de cuándo es.
 */
export function ConnectionBanner({ savedOn = null }: { savedOn?: string | null }) {
  const online = useOnline();
  if (online) return null;
  return (
    <View accessibilityRole="alert" style={styles.banner}>
      <WifiOff color={colors.warning} size={20} />
      <Text style={[text.small, styles.message]}>
        {savedOn
          ? `Sin conexión · Catálogo guardado el ${shortDateTime(savedOn)}`
          : "Sin conexión. Lo que necesita internet no está disponible."}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  message: { flexShrink: 1, color: colors.warning },
  banner: {
    flexDirection: "row",
    alignItems: "center",
    gap: space["2"],
    paddingHorizontal: space["4"],
    paddingVertical: space["2"],
    backgroundColor: colors["warning-bg"],
  },
});
