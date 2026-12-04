// Los aliados, la entrada del catálogo (HU-CAT-004), y el acceso a buscar en todos a la vez.
import { Link } from "expo-router";
import { ChevronRight, Search } from "lucide-react-native";
import { FlatList, Pressable, StyleSheet, Text } from "react-native";

import { messageOf, problemOf } from "../../../api/api";
import { usePartners } from "../../../catalog/queries";
import { colors, radius, space, text, TOUCH } from "../../../ui/theme";
import { Loading, Notice, Screen } from "../../../ui/ui";

export default function CatalogScreen() {
  const partners = usePartners();

  return (
    <Screen>
      <Link asChild href="/catalog/search">
        <Pressable accessibilityRole="search" accessibilityLabel="Buscar en todo el catálogo" style={styles.search}>
          <Search color={colors["text-muted"]} />
          <Text style={text.small}>Buscar en todo el catálogo…</Text>
        </Pressable>
      </Link>
      <Text accessibilityRole="header" style={text.h2}>
        Aliados
      </Text>
      {partners.isPending ? (
        <Loading />
      ) : partners.isError ? (
        <Notice tone="error">{messageOf(problemOf(partners.error))}</Notice>
      ) : (
        <FlatList
          contentContainerStyle={styles.list}
          data={partners.data}
          keyExtractor={(partner) => String(partner.partnerId)}
          ListEmptyComponent={<Text style={text.body}>Todavía no hay aliados en el catálogo.</Text>}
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
        />
      )}
    </Screen>
  );
}

const styles = StyleSheet.create({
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
