// Las piezas del catálogo de campo: la tarjeta de producto en su variante sin precio, sin carrito y sin stock
// (12-ux-ui/design-system.md#tarjeta-de-producto) y la lista con "Cargar más".
import { Link } from "expo-router";
import { ImageOff } from "lucide-react-native";
import { Animated, FlatList, Image, Pressable, StyleSheet, Text, useWindowDimensions, View } from "react-native";

import { messageOf, problemOf } from "../api/api";
import { columnsFor } from "../ui/layout";
import { colors, fontFamily, fontSize, radius, space, text } from "../ui/theme";
import { Button, Loading, Notice } from "../ui/ui";
import type { ProductSummary, useProducts } from "./queries";

export function useColumns(): number {
  return columnsFor(useWindowDimensions());
}

export function ProductCard({ product }: { product: ProductSummary }) {
  return (
    <Link asChild href={{ pathname: "/catalog/product/[slug]", params: { slug: product.slug } }}>
      <Pressable accessibilityRole="link" style={styles.card}>
        <View>
          <Picture uri={product.mainImageUrl} />
          {product.presentationCount > 1 ? (
            <Text style={styles.badge}>{`${product.presentationCount} presentaciones`}</Text>
          ) : null}
        </View>
        <Text numberOfLines={2} style={text.h3}>
          {product.name}
        </Text>
        <Text style={text.small}>{product.brandName}</Text>
      </Pressable>
    </Link>
  );
}

export function Picture({ uri, large = false, label }: { uri?: string | null; large?: boolean; label?: string }) {
  if (!uri) {
    return (
      <View accessibilityLabel="Sin imagen" style={[styles.picture, large && styles.large, styles.empty]}>
        <ImageOff color={colors["text-muted"]} />
      </View>
    );
  }
  return (
    <Image
      accessibilityIgnoresInvertColors
      accessibilityLabel={label}
      resizeMode="contain"
      source={{ uri }}
      style={[styles.picture, large && styles.large]}
    />
  );
}

/** La lista de productos de una consulta, con su vacío, su error y "Cargar más". */
export function ProductGrid({
  query,
  empty,
  onScroll,
  header,
  listRef,
}: {
  query: ReturnType<typeof useProducts>;
  empty: string;
  /** Un `Animated.event`, para lo que sigue al desplazamiento. */
  onScroll?: React.ComponentProps<typeof Animated.FlatList>["onScroll"];
  /** Lo que va arriba de los productos y se va con ellos (los segmentos). Se ve también mientras carga o si no hay. */
  header?: React.ReactElement;
  /** Para volver arriba, por ejemplo al cambiar de segmento. */
  listRef?: React.Ref<FlatList<ProductSummary>>;
}) {
  const columns = useColumns();
  const items = query.data?.pages.flatMap((page) => page.items) ?? [];
  return (
    <Animated.FlatList
      ref={listRef}
      columnWrapperStyle={columns > 1 ? styles.row : undefined}
      contentContainerStyle={styles.list}
      data={items}
      key={columns}
      keyExtractor={(item) => item.productId}
      ListEmptyComponent={
        query.isPending ? (
          <Loading />
        ) : query.isError ? (
          <Notice tone="error">{messageOf(problemOf(query.error))}</Notice>
        ) : (
          <Text style={text.body}>{empty}</Text>
        )
      }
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
      ListHeaderComponent={header}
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
  list: { gap: space["4"], paddingBottom: space["6"] },
  row: { gap: space["4"] },
  card: { gap: space["2"], padding: space["3"], borderRadius: radius.lg, backgroundColor: colors.surface },
  picture: { width: "100%", aspectRatio: 1, borderRadius: radius.md, backgroundColor: colors.surface },
  large: { maxWidth: 420 },
  empty: { alignItems: "center", justifyContent: "center", backgroundColor: colors["accent-pale"] },
  // Como en el prototipo: sobre la imagen, arriba a la izquierda
  badge: {
    position: "absolute",
    top: space["2"],
    left: space["2"],
    paddingHorizontal: space["2"],
    paddingVertical: space["1"],
    borderRadius: radius.pill,
    overflow: "hidden",
    backgroundColor: colors["brand-dark"],
    color: colors["on-brand"],
    fontFamily: fontFamily.button,
    fontSize: fontSize.small,
  },
});
