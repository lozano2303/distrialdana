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

/** Tres caben sobre la imagen más angosta (unos 150 px, el celular en 2 columnas). */
const THUMBNAIL = 44;

export function useColumns(): number {
  return columnsFor(useWindowDimensions());
}

/** El detalle, con una presentación escogida si se sabe cuál. */
function detailOf(slug: string, presentation: string | null) {
  return {
    pathname: "/catalog/product/[slug]" as const,
    params: presentation ? { slug, presentation } : { slug },
  };
}

export function ProductCard({ product }: { product: ProductSummary }) {
  return (
    <Link asChild href={detailOf(product.slug, product.mainPresentationId)}>
      <Pressable accessibilityRole="link" style={styles.card}>
        <View>
          <Picture uri={product.mainImageUrl} />
          <Thumbnails product={product} />
        </View>
        <Text numberOfLines={2} style={text.h3}>
          {product.name}
        </Text>
        <Text style={text.small}>{product.brandName}</Text>
      </Pressable>
    </Link>
  );
}

/**
 * Las miniaturas de las presentaciones, sobre el borde derecho de la imagen (navigation-map.md#app-de-campo): hasta 3, o 2 y
 * "+N" con las que faltan. Cada una abre el detalle con esa presentación escogida.
 */
function Thumbnails({ product }: { product: ProductSummary }) {
  const { presentationCount: count, presentationImages: images } = product;
  // Las otras presentaciones: la de la imagen principal ya se ve
  const others = count - (product.mainPresentationId ? 1 : 0);
  if (count <= 1 || others <= 0) return null;
  const shown = images.length === others && others <= 3 ? images : images.slice(0, 2);
  const rest = others - shown.length;
  return (
    <View style={styles.thumbnails}>
      {shown.map((image, index) => (
        <Link key={image.presentationId} asChild href={detailOf(product.slug, image.presentationId)}>
          <Pressable accessibilityLabel={`Ver la presentación ${index + 1} de ${count}`} accessibilityRole="link" style={styles.thumbnail}>
            <Image accessibilityIgnoresInvertColors resizeMode="contain" source={{ uri: image.url }} style={styles.thumbnailImage} />
          </Pressable>
        </Link>
      ))}
      {rest > 0 ? (
        <View accessibilityLabel={`${rest} presentaciones más`} style={[styles.thumbnail, styles.more]}>
          <Text style={styles.moreText}>{`+${rest}`}</Text>
        </View>
      ) : null}
    </View>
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
  // Sobre la imagen, para que la tarjeta no pierda tamaño
  thumbnails: { position: "absolute", top: space["1"], right: space["1"], gap: space["1"] },
  thumbnail: {
    width: THUMBNAIL,
    height: THUMBNAIL,
    borderWidth: 2,
    borderColor: colors.surface,
    borderRadius: radius.md,
    overflow: "hidden",
    backgroundColor: colors.bg,
  },
  thumbnailImage: { width: "100%", height: "100%" },
  more: { alignItems: "center", justifyContent: "center", backgroundColor: colors["brand-dark"] },
  moreText: { fontFamily: fontFamily.button, fontSize: fontSize.small, color: colors["on-brand"] },
});
