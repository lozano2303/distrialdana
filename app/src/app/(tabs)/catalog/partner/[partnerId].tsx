// Un aliado: sus segmentos arriba y los productos del segmento escogido (wireframe 8 de 12-ux-ui/wireframes.md).
import { Stack, useLocalSearchParams } from "expo-router";
import { ListFilter } from "lucide-react-native";
import { useRef, useState } from "react";
import { Animated, FlatList, Pressable, ScrollView, StyleSheet, Text, View } from "react-native";

import { ProductGrid } from "../../../../catalog/CatalogParts";
import { useProducts, useSegments, type ProductSummary } from "../../../../catalog/queries";
import { useRevealPast } from "../../../../ui/layout";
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
  // Los segmentos van arriba de los productos y se van con ellos; pasada la fila, quedan en una pestaña que abre una
  // barra lateral (12-ux-ui/design-system.md#otros)
  const tab = useRevealPast(ROW_HEIGHT);

  const options = [{ segmentId: undefined, name: "Todos" }, ...(segments.data ?? [])];
  const current = options.find((option) => option.segmentId === segmentId)?.name ?? "Todos";
  const choose = (id: number | undefined) => {
    setSegmentId(id);
    tab.setOpen(false);
    list.current?.scrollToOffset({ offset: 0, animated: false });
  };

  const row = (
    <ScrollView contentContainerStyle={styles.chips} horizontal showsHorizontalScrollIndicator={false} style={styles.row}>
      {options.map((option) => (
        <Chip
          key={option.segmentId ?? "all"}
          label={option.name}
          onPress={() => setSegmentId(option.segmentId)}
          selected={segmentId === option.segmentId}
        />
      ))}
    </ScrollView>
  );

  return (
    <Screen>
      <Stack.Screen options={{ title: params.name ?? "Aliado" }} />
      <View style={styles.area}>
        <ProductGrid
          empty="Este aliado todavía no tiene productos en este segmento."
          header={row}
          listRef={list}
          onScroll={tab.onScroll}
          query={products}
        />
        {/* Entra desde la derecha siguiendo el dedo; solo se puede tocar cuando la fila ya se fue */}
        <Animated.View
          aria-hidden={!tab.past}
          pointerEvents={tab.past ? "box-none" : "none"}
          style={[
            styles.tabWrap,
            {
              opacity: tab.reveal,
              transform: [{ translateX: tab.reveal.interpolate({ inputRange: [0, 1], outputRange: [48, 0] }) }],
            },
          ]}
        >
          <Pressable
            accessibilityLabel={`Segmentos, ahora ${current}`}
            accessibilityRole="button"
            accessibilityState={{ expanded: tab.open }}
            onPress={() => tab.setOpen(true)}
            style={styles.tab}
          >
            <ListFilter color={colors["on-accent"]} size={20} />
            <Text numberOfLines={1} style={styles.tabLabel}>
              {current}
            </Text>
          </Pressable>
        </Animated.View>
        <SidePanel onClose={() => tab.setOpen(false)} testID="segment-panel" title="Segmentos" visible={tab.open}>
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

/** El alto de la fila de segmentos: el chip y un respiro antes de las tarjetas. Pasado esto, sale la pestaña. */
const ROW_HEIGHT = TOUCH + space["3"];

const styles = StyleSheet.create({
  area: { flex: 1, overflow: "hidden" },
  row: { flexGrow: 0, marginBottom: space["3"] },
  chips: { gap: space["2"] },
  // Pegada al borde derecho, arriba, con la esquina de afuera recta
  tabWrap: { position: "absolute", top: space["2"], right: 0 },
  tab: {
    minHeight: TOUCH,
    maxWidth: 220,
    flexDirection: "row",
    alignItems: "center",
    gap: space["2"],
    paddingLeft: space["4"],
    paddingRight: space["3"],
    borderTopLeftRadius: radius.pill,
    borderBottomLeftRadius: radius.pill,
    backgroundColor: colors.accent,
    elevation: 6,
    shadowColor: "#000",
    shadowOpacity: 0.2,
    shadowRadius: 8,
    shadowOffset: { width: -2, height: 2 },
  },
  tabLabel: { flexShrink: 1, fontFamily: fontFamily.bodyMedium, fontSize: fontSize.small, color: colors["on-accent"] },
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
