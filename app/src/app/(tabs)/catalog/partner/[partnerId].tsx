// Un aliado: sus segmentos arriba y los productos del segmento escogido (wireframe 8 de 12-ux-ui/wireframes.md).
import { Stack, useLocalSearchParams } from "expo-router";
import { useState } from "react";
import { Animated, Pressable, ScrollView, StyleSheet, Text, View } from "react-native";

import { ProductGrid } from "../../../../catalog/CatalogParts";
import { useProducts, useSegments } from "../../../../catalog/queries";
import { useFloatingBar } from "../../../../ui/layout";
import { colors, fontFamily, fontSize, radius, space, TOUCH } from "../../../../ui/theme";
import { Screen } from "../../../../ui/ui";

export default function PartnerScreen() {
  const params = useLocalSearchParams<{ partnerId: string; name?: string }>();
  const partnerId = Number(params.partnerId);
  const segments = useSegments(partnerId);
  // Sin escoger, todos los productos del aliado
  const [segmentId, setSegmentId] = useState<number | undefined>(undefined);
  const products = useProducts({ partnerId, segmentId });
  // Los segmentos flotan sobre los productos: se van al bajar y vuelven al subir (12-ux-ui/design-system.md#otros)
  const bar = useFloatingBar(BAR_HEIGHT);

  return (
    <Screen>
      <Stack.Screen options={{ title: params.name ?? "Aliado" }} />
      <View style={styles.area}>
        <ProductGrid
          empty="Este aliado todavía no tiene productos en este segmento."
          onScroll={bar.onScroll}
          query={products}
          topInset={BAR_HEIGHT}
        />
        <Animated.View style={[styles.bar, { transform: [{ translateY: bar.translateY }] }]} testID="segment-bar">
          <ScrollView contentContainerStyle={styles.chips} horizontal showsHorizontalScrollIndicator={false}>
            <Chip label="Todos" onPress={() => setSegmentId(undefined)} selected={segmentId === undefined} />
            {(segments.data ?? []).map((segment) => (
              <Chip
                key={segment.segmentId}
                label={segment.name}
                onPress={() => setSegmentId(segment.segmentId)}
                selected={segmentId === segment.segmentId}
              />
            ))}
          </ScrollView>
        </Animated.View>
      </View>
    </Screen>
  );
}

function Chip({ label, selected, onPress }: { label: string; selected: boolean; onPress: () => void }) {
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ selected }}
      onPress={onPress}
      style={[styles.chip, selected && styles.selected]}
    >
      <Text style={[styles.chipLabel, selected && styles.selectedLabel]}>{label}</Text>
    </Pressable>
  );
}

/** El alto de la fila de segmentos: el chip y un respiro antes de las tarjetas. */
const BAR_HEIGHT = TOUCH + space["3"];

const styles = StyleSheet.create({
  // Lo que se desliza fuera de la vista no se pinta sobre el encabezado
  area: { flex: 1, overflow: "hidden" },
  bar: { position: "absolute", top: 0, left: 0, right: 0, height: BAR_HEIGHT, backgroundColor: colors.bg },
  chips: { gap: space["2"] },
  chip: {
    minHeight: TOUCH,
    justifyContent: "center",
    paddingHorizontal: space["4"],
    borderRadius: radius.pill,
    borderWidth: 1,
    borderColor: colors["border-control"],
    backgroundColor: colors.surface,
  },
  selected: { backgroundColor: colors.accent, borderColor: colors.accent },
  chipLabel: { fontFamily: fontFamily.bodyMedium, fontSize: fontSize.small, color: colors.text },
  selectedLabel: { color: colors["on-accent"] },
});
