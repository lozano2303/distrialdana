// El detalle de un producto para mostrarle al cliente: imagen grande, marca y presentaciones, que se escogen como en el
// prototipo. Sin precio, sin carrito y sin stock, aunque la API mande las cajas disponibles por tener sesión (HU-CAT-004 CA1).
import { Stack, useLocalSearchParams } from "expo-router";
import { useState } from "react";
import { Pressable, ScrollView, StyleSheet, Text, View } from "react-native";

import { messageOf, problemOf } from "../../../../api/api";
import { Picture } from "../../../../catalog/CatalogParts";
import { useProduct } from "../../../../catalog/queries";
import { colors, radius, space, text, TOUCH } from "../../../../ui/theme";
import { Loading, Notice } from "../../../../ui/ui";

export default function ProductScreen() {
  // presentation: la que se tocó en la miniatura de la tarjeta
  const { slug, presentation } = useLocalSearchParams<{ slug: string; presentation?: string }>();
  const product = useProduct(slug);

  if (product.isPending) return <Loading />;
  if (product.isError) {
    return (
      <View style={styles.page}>
        <Notice tone="error">{messageOf(problemOf(product.error))}</Notice>
      </View>
    );
  }
  if (!product.data) {
    return (
      <View style={styles.page}>
        <Text style={text.body}>No encontramos este producto. Puede que ya no esté en el catálogo.</Text>
      </View>
    );
  }

  const { name, brand, description, images, presentations } = product.data;
  return (
    <ProductDetail
      key={`${product.data.productId}-${presentation ?? ""}`}
      brand={brand.name}
      description={description}
      images={images}
      initial={presentation}
      name={name}
      presentations={presentations}
    />
  );
}

type Detail = NonNullable<ReturnType<typeof useProduct>["data"]>;
type Presentation = Detail["presentations"][number];

/** La imagen de la presentación; si no tiene, la del producto en general; si tampoco, la primera. */
function imageFor(images: Detail["images"], presentationId: string | undefined) {
  const sorted = [...images].sort((a, b) => a.sortOrder - b.sortOrder);
  return (
    sorted.find((image) => image.presentationId === presentationId) ??
    sorted.find((image) => !image.presentationId) ??
    sorted[0]
  );
}

const boxOf = (presentation: Presentation) => `Caja × ${presentation.unitsPerBox}`;

// Como en el prototipo: se escoge la presentación y cambian la imagen y la información (navigation-map.md#app-de-campo)
function ProductDetail({
  name,
  brand,
  description,
  images,
  presentations,
  initial,
}: {
  initial?: string;
  name: string;
  brand: string;
  description?: string | null;
  images: Detail["images"];
  presentations: Detail["presentations"];
}) {
  const [selectedId, setSelectedId] = useState(initial ?? presentations[0]?.presentationId);
  const selected = presentations.find((presentation) => presentation.presentationId === selectedId) ?? presentations[0];
  const picture = imageFor(images, selected?.presentationId);

  return (
    <ScrollView contentContainerStyle={styles.page}>
      <Stack.Screen options={{ title: name }} />
      <View style={styles.layout}>
        <View style={styles.imageColumn}>
          <Picture large label={`Imagen de ${selected?.shortName ?? name}`} uri={picture?.url} />
        </View>
        <View style={styles.info}>
          <Text accessibilityRole="header" style={text.h1}>
            {name}
          </Text>
          <Text style={text.small}>{brand}</Text>
          {description ? <Text style={text.body}>{description}</Text> : null}
          {presentations.length > 1 ? (
            <>
              <Text accessibilityRole="header" style={text.h3}>
                {`Presentaciones disponibles (${presentations.length})`}
              </Text>
              <View accessibilityRole="radiogroup" style={styles.options}>
                {presentations.map((presentation) => {
                  const checked = presentation.presentationId === selected?.presentationId;
                  return (
                    <Pressable
                      key={presentation.presentationId}
                      accessibilityLabel={`${presentation.shortName}, Ref. ${presentation.reference}, ${boxOf(presentation)}`}
                      accessibilityRole="radio"
                      accessibilityState={{ checked }}
                      onPress={() => setSelectedId(presentation.presentationId)}
                      style={[styles.option, checked && styles.checked]}
                    >
                      <Text style={text.body}>{presentation.shortName}</Text>
                      <Text style={text.small}>Ref. {presentation.reference}</Text>
                      <Text style={text.small}>{boxOf(presentation)}</Text>
                    </Pressable>
                  );
                })}
              </View>
            </>
          ) : null}
          {selected ? (
            <View accessibilityLabel="Información adicional" style={styles.card}>
              <Text accessibilityRole="header" style={text.h3}>
                Información adicional
              </Text>
              <Row label="Presentación" value={selected.shortName} />
              <Row label="Referencia" value={selected.reference} />
              {selected.packaging ? <Row label="Empaque" value={selected.packaging} /> : null}
              <Row label="Embalaje" value={boxOf(selected)} />
            </View>
          ) : null}
        </View>
      </View>
    </ScrollView>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <View style={styles.row}>
      <Text style={text.small}>{label}</Text>
      <Text style={text.body}>{value}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  page: { padding: space["4"], gap: space["4"], backgroundColor: colors.bg },
  // En la tablet horizontal, imagen a la izquierda y datos a la derecha; en el celular, una columna
  layout: { flexDirection: "row", flexWrap: "wrap", gap: space["6"] },
  imageColumn: { flexGrow: 1, flexBasis: 280, maxWidth: 420 },
  info: { flexGrow: 1, flexBasis: 280, gap: space["3"] },
  options: { flexDirection: "row", flexWrap: "wrap", gap: space["3"] },
  option: {
    flexGrow: 1,
    flexBasis: 160,
    minHeight: TOUCH,
    gap: space["1"],
    padding: space["3"],
    borderWidth: 2,
    borderColor: colors.border,
    borderRadius: radius.md,
    backgroundColor: colors.surface,
  },
  checked: { borderColor: colors.accent, backgroundColor: colors["accent-pale"] },
  card: { gap: space["2"], padding: space["4"], borderRadius: radius.lg, backgroundColor: colors.surface },
  row: { gap: space["1"] },
});
