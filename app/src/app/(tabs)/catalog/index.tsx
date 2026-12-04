// Los aliados, la entrada del catálogo (HU-CAT-004), y el acceso a buscar en todos a la vez.
import { Link } from "expo-router";
import { ChevronRight, Search } from "lucide-react-native";
import { FlatList, Pressable, StyleSheet, Text, View } from "react-native";

import { messageOf, problemOf } from "../../../api/api";
import { usePartners } from "../../../catalog/queries";
import { colors, radius, space, text, TOUCH } from "../../../ui/theme";
import { Loading, Notice, Screen } from "../../../ui/ui";

export default function CatalogScreen() {
  const partners = usePartners();

  // El buscador y el título van dentro de la lista y se van con ella al desplazarse (12-ux-ui/design-system.md#otros)
  const header = (
    <View style={styles.header}>
      <Link asChild href="/catalog/search">
        <Pressable accessibilityRole="search" accessibilityLabel="Buscar en todo el catálogo" style={styles.search}>
          <Search color={colors["text-muted"]} />
          <Text style={text.small}>Buscar en todo el catálogo…</Text>
        </Pressable>
      </Link>
      <Text accessibilityRole="header" style={text.h2}>
        Aliados
      </Text>
    </View>
  );

  return (
    <Screen>
      <FlatList
        contentContainerStyle={styles.list}
        data={partners.data ?? []}
        keyExtractor={(partner) => String(partner.partnerId)}
        ListEmptyComponent={
          partners.isPending ? (
            <Loading />
          ) : partners.isError ? (
            <Notice tone="error">{messageOf(problemOf(partners.error))}</Notice>
          ) : (
            <Text style={text.body}>Todavía no hay aliados en el catálogo.</Text>
          )
        }
        ListHeaderComponent={header}
        renderItem={({ item }) => (
          <Link
            asChild
            href={{ pathname: "/catalog/partner/[partnerId]", params: { partnerId: String(item.partnerId), name: item.name } }}
          >
            <Pressable accessibilityRole="link" style={styles.partner}>
              <Text style={[text.h3, styles.grow]}>{item.name}</Text>
              <ChevronRight color={colors["text-muted"]} />
            </Pressable>
          </Link>
        )}
        testID="partner-list"
      />
    </Screen>
  );
}

const styles = StyleSheet.create({
  header: { gap: space["4"], paddingBottom: space["2"] },
  search: {
    minHeight: TOUCH,
    flexDirection: "row",
    alignItems: "center",
    gap: space["2"],
    paddingHorizontal: space["3"],
    borderWidth: 1,
    borderColor: colors["border-control"],
    borderRadius: radius.md,
    backgroundColor: colors.surface,
  },
  list: { gap: space["2"], paddingBottom: space["6"] },
  partner: {
    minHeight: TOUCH + space["2"],
    flexDirection: "row",
    alignItems: "center",
    paddingHorizontal: space["4"],
    borderRadius: radius.md,
    backgroundColor: colors.surface,
  },
  grow: { flex: 1 },
});
