// Un aliado: sus segmentos arriba y los productos del segmento escogido (wireframe 8 de 12-ux-ui/wireframes.md).
import { Stack, useLocalSearchParams } from "expo-router";
import { ListFilter } from "lucide-react-native";
import { useRef, useState } from "react";
import { Animated, FlatList, Pressable, ScrollView, StyleSheet, Text, View } from "react-native";

import { ProductGrid } from "../../../../catalog/CatalogParts";
import { useProducts, useSegments, type ProductSummary } from "../../../../catalog/queries";
import { useFloatingBar } from "../../../../ui/layout";
import { SidePanel } from "../../../../ui/SidePanel";
import { colors, fontFamily, fontSize, radius, space, TOUCH } from "../../../../ui/theme";
import { Screen } from "../../../../ui/ui";

export default function PartnerScreen() {
  const params = useLocalSearchParams<{ partnerId: string; name?: string }>();
  const partnerId = Number(params.partnerId);
  const segments = useSegments(partnerId);
  // Sin escoger, todos los productos del aliado
  const [segmentId, setSegmentId] = useState<number | undefined>(undefined);
  const products = useProducts({ partnerId, segmentId });
  const list = useRef<FlatList<ProductSummary>>(null);
  // Los segmentos flotan sobre los productos: al bajar se van y quedan en una pestaña que abre una barra lateral;
  // al subir vuelven (12-ux-ui/design-system.md#otros)
  const bar = useFloatingBar(BAR_HEIGHT);

  const options = [{ segmentId: undefined, name: "Todos" }, ...(segments.data ?? [])];
  const choose = (id: number | undefined) => {
    setSegmentId(id);
    bar.setOpen(false);
    list.current?.scrollToOffset({ offset: 0, animated: false });
  };

  return (
    <Screen>
      <Stack.Screen options={{ title: params.name ?? "Aliado" }} />
      <View style={styles.area}>
        <ProductGrid
          empty="Este aliado todavía no tiene productos en este segmento."
          listRef={list}
          onScroll={bar.onScroll}
          query={products}
          topInset={BAR_HEIGHT}
        />
        <Animated.View style={[styles.bar, { transform: [{ translateY: bar.translateY }] }]} testID="segment-bar">
          <ScrollView contentContainerStyle={styles.chips} horizontal showsHorizontalScrollIndicator={false}>
            {options.map((option) => (
              <Chip
                key={option.segmentId ?? "all"}
                label={option.name}
                onPress={() => setSegmentId(option.segmentId)}
                selected={segmentId === option.segmentId}
              />
            ))}
          </ScrollView>
        </Animated.View>
        {bar.gone ? (
          <Pressable
            accessibilityLabel="Segmentos"
            accessibilityRole="button"
            accessibilityState={{ expanded: bar.open }}
            onPress={() => bar.setOpen(true)}
            style={styles.handle}
          >
            <ListFilter color={colors["on-accent"]} />
          </Pressable>
        ) : null}
        <SidePanel onClose={() => bar.setOpen(false)} testID="segment-panel" title="Segmentos" visible={bar.open}>
          {options.map((option) => (
            <Chip
              key={option.segmentId ?? "all"}
              label={option.name}
              onPress={() => choose(option.segmentId)}
              selected={segmentId === option.segmentId}
            />
          ))}
        </SidePanel>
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
  // Pegada al borde derecho, con la esquina de afuera recta
  handle: {
    position: "absolute",
    top: space["2"],
    right: -space["4"],
    width: TOUCH + space["4"],
    height: TOUCH,
    paddingRight: space["4"],
    alignItems: "center",
    justifyContent: "center",
    borderTopLeftRadius: radius.pill,
    borderBottomLeftRadius: radius.pill,
    backgroundColor: colors.accent,
    elevation: 4,
    shadowColor: "#000",
    shadowOpacity: 0.15,
    shadowRadius: 6,
    shadowOffset: { width: -1, height: 1 },
  },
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
