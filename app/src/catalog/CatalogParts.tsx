// Las piezas del catálogo de campo: la tarjeta de producto en su variante sin precio, sin carrito y sin stock
// (12-ux-ui/design-system.md#tarjeta-de-producto) y la lista con "Cargar más".
import { Link } from "expo-router";
import { ImageOff } from "lucide-react-native";
import { Animated, FlatList, Image, Pressable, StyleSheet, Text, useWindowDimensions, View } from "react-native";

import { messageOf, problemOf } from "../api/api";
import { columnsFor } from "../ui/layout";
import { colors, radius, space, text } from "../ui/theme";
import { Button, Loading, Notice } from "../ui/ui";
import type { ProductSummary, useProducts } from "./queries";

export function useColumns(): number {
  return columnsFor(useWindowDimensions());
}

export function ProductCard({ product }: { product: ProductSummary }) {
  return (
    <Link asChild href={{ pathname: "/catalog/product/[slug]", params: { slug: product.slug } }}>
      <Pressable accessibilityRole="link" style={styles.card}>
        <Picture uri={product.mainImageUrl} />
        <Text numberOfLines={2} style={text.h3}>
          {product.name}
        </Text>
        <Text style={text.small}>{product.brandName}</Text>
      </Pressable>
    </Link>
  );
}

export function Picture({ uri, large = false }: { uri?: string | null; large?: boolean }) {
  if (!uri) {
    return (
      <View accessibilityLabel="Sin imagen" style={[styles.picture, large && styles.large, styles.empty]}>
        <ImageOff color={colors["text-muted"]} />
      </View>
    );
  }
  return <Image accessibilityIgnoresInvertColors resizeMode="contain" source={{ uri }} style={[styles.picture, large && styles.large]} />;
}

/** La lista de productos de una consulta, con su vacío, su error y "Cargar más". */
export function ProductGrid({
  query,
  empty,
  onScroll,
  topInset = 0,
  listRef,
}: {
  query: ReturnType<typeof useProducts>;
  empty: string;
  /** Un `Animated.event`, para lo que flota sobre la lista. */
  onScroll?: React.ComponentProps<typeof Animated.FlatList>["onScroll"];
  /** El alto de lo que flota encima: la lista empieza debajo y luego pasa por detrás. */
  topInset?: number;
  /** Para volver arriba, por ejemplo al cambiar de segmento. */
  listRef?: React.Ref<FlatList<ProductSummary>>;
}) {
  const columns = useColumns();
  const inset = { paddingTop: topInset };
  if (query.isPending) {
    return (
      <View style={[styles.state, inset]}>
        <Loading />
      </View>
    );
  }
  if (query.isError) {
    return (
      <View style={inset}>
        <Notice tone="error">{messageOf(problemOf(query.error))}</Notice>
      </View>
    );
  }
  const items = query.data.pages.flatMap((page) => page.items);
  if (items.length === 0) {
    return (
      <View style={inset}>
        <Text style={text.body}>{empty}</Text>
      </View>
    );
  }
  return (
    <Animated.FlatList
      ref={listRef}
      columnWrapperStyle={columns > 1 ? styles.row : undefined}
      contentContainerStyle={[styles.list, inset]}
      data={items}
      key={columns}
      keyExtractor={(item) => item.productId}
      ListFooterComponent={
        query.hasNextPage ? (
          <Button
            label="Cargar más"
            loading={query.isFetchingNextPage}
            onPress={() => void query.fetchNextPage()}
            variant="secondary"
          />
        ) : undefined
      }
      numColumns={columns}
      onScroll={onScroll}
      scrollEventThrottle={16}
      testID="product-list"
      renderItem={({ item }) => (
        <View style={{ flex: 1 / columns }}>
          <ProductCard product={item} />
        </View>
      )}
    />
  );
}

const styles = StyleSheet.create({
  state: { flex: 1 },
  list: { gap: space["4"], paddingBottom: space["6"] },
  row: { gap: space["4"] },
  card: { gap: space["2"], padding: space["3"], borderRadius: radius.lg, backgroundColor: colors.surface },
  picture: { width: "100%", aspectRatio: 1, borderRadius: radius.md, backgroundColor: colors.surface },
  large: { maxWidth: 420 },
  empty: { alignItems: "center", justifyContent: "center", backgroundColor: colors["accent-pale"] },
});
