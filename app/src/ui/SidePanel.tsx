// Una barra lateral que entra desde la derecha, encima del contenido y sin moverlo (12-ux-ui/design-system.md#otros).
// Se desliza en el hilo nativo; al cerrarse, se va antes de desmontarse.
import { X } from "lucide-react-native";
import { useEffect, useState, type ReactNode } from "react";
import { Animated, Pressable, ScrollView, StyleSheet, Text, View } from "react-native";

import { colors, space, text, TOUCH } from "./theme";

export const PANEL_WIDTH = 240;

interface SidePanelProps {
  title: string;
  visible: boolean;
  onClose: () => void;
  children: ReactNode;
  testID?: string;
}

export function SidePanel({ title, visible, onClose, children, testID }: SidePanelProps) {
  // Sigue montada mientras sale, para que no desaparezca de golpe
  const [mounted, setMounted] = useState(visible);
  const [x] = useState(() => new Animated.Value(PANEL_WIDTH));
  if (visible && !mounted) setMounted(true);

  useEffect(() => {
    if (!mounted) return;
    Animated.timing(x, { toValue: visible ? 0 : PANEL_WIDTH, duration: 200, useNativeDriver: true }).start(({ finished }) => {
      if (finished && !visible) setMounted(false);
    });
  }, [mounted, visible, x]);

  if (!mounted) return null;
  return (
    <>
      {/* Tocar fuera la cierra */}
      <Pressable accessibilityLabel={`Cerrar ${title.toLowerCase()}`} onPress={onClose} style={StyleSheet.absoluteFill} />
      <Animated.View style={[styles.panel, { transform: [{ translateX: x }] }]} testID={testID}>
        <View style={styles.head}>
          <Text accessibilityRole="header" style={[text.h3, styles.grow]}>
            {title}
          </Text>
          <Pressable accessibilityLabel={`Cerrar ${title.toLowerCase()}`} accessibilityRole="button" onPress={onClose} style={styles.close}>
            <X color={colors.text} />
          </Pressable>
        </View>
        <ScrollView contentContainerStyle={styles.body}>{children}</ScrollView>
      </Animated.View>
    </>
  );
}

const styles = StyleSheet.create({
  panel: {
    position: "absolute",
    top: 0,
    right: 0,
    bottom: 0,
    width: PANEL_WIDTH,
    backgroundColor: colors.surface,
    borderTopLeftRadius: 16,
    borderBottomLeftRadius: 16,
    elevation: 8,
    shadowColor: "#000",
    shadowOpacity: 0.15,
    shadowRadius: 12,
    shadowOffset: { width: -2, height: 0 },
  },
  head: { flexDirection: "row", alignItems: "center", paddingLeft: space["4"], paddingTop: space["2"] },
  grow: { flex: 1 },
  close: { width: TOUCH, height: TOUCH, alignItems: "center", justifyContent: "center" },
  body: { gap: space["2"], padding: space["4"] },
});
