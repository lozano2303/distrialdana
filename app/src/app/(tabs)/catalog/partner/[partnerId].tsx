// Un aliado: sus segmentos arriba y los productos del segmento escogido (wireframe 8 de 12-ux-ui/wireframes.md).
import { Stack, useLocalSearchParams } from "expo-router";
import { useState } from "react";
import { Pressable, ScrollView, StyleSheet, Text } from "react-native";

import { ProductGrid } from "../../../../catalog/CatalogParts";
import { useProducts, useSegments } from "../../../../catalog/queries";
import { colors, fontFamily, fontSize, radius, space, TOUCH } from "../../../../ui/theme";
import { useHideOnScroll } from "../../../../ui/layout";
import { Screen } from "../../../../ui/ui";

export default function PartnerScreen() {
  const params = useLocalSearchParams<{ partnerId: string; name?: string }>();
  const partnerId = Number(params.partnerId);
  const segments = useSegments(partnerId);
  // Sin escoger, todos los productos del aliado
  const [segmentId, setSegmentId] = useState<number | undefined>(undefined);
  const products = useProducts({ partnerId, segmentId });
  // Al bajar por los productos, los segmentos ceden su alto a las tarjetas (12-ux-ui/design-system.md#otros)
  const chips = useHideOnScroll();

  return (
    <Screen>
      <Stack.Screen options={{ title: params.name ?? "Aliado" }} />
      {chips.visible ? (
        <ScrollView contentContainerStyle={styles.chips} horizontal showsHorizontalScrollIndicator={false} style={styles.chipBar}>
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
      ) : null}
      <ProductGrid
        empty="Este aliado todavía no tiene productos en este segmento."
        onScroll={chips.onScroll}
        query={products}
      />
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

const styles = StyleSheet.create({
  chipBar: { flexGrow: 0 },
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
