// El detalle de un producto para mostrarle al cliente: imagen grande, marca y presentaciones. Sin precio, sin carrito
// y sin stock, aunque la API mande las cajas disponibles por tener sesión (HU-CAT-004 CA1).
import { Stack, useLocalSearchParams } from "expo-router";
import { ScrollView, StyleSheet, Text, View } from "react-native";

import { messageOf, problemOf } from "../../../../api/api";
import { Picture } from "../../../../catalog/CatalogParts";
import { useProduct } from "../../../../catalog/queries";
import { colors, radius, space, text } from "../../../../ui/theme";
import { Loading, Notice } from "../../../../ui/ui";

export default function ProductScreen() {
  const { slug } = useLocalSearchParams<{ slug: string }>();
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
  const main = [...images].sort((a, b) => a.sortOrder - b.sortOrder)[0];
  return (
    <ScrollView contentContainerStyle={styles.page}>
      <Stack.Screen options={{ title: name }} />
      <View style={styles.layout}>
        <View style={styles.imageColumn}>
          <Picture large uri={main?.url} />
        </View>
        <View style={styles.info}>
          <Text accessibilityRole="header" style={text.h1}>
            {name}
          </Text>
          <Text style={text.small}>{brand.name}</Text>
          {description ? <Text style={text.body}>{description}</Text> : null}
          <Text accessibilityRole="header" style={text.h3}>
            Presentaciones
          </Text>
          {presentations.map((presentation) => (
            <View key={presentation.presentationId} style={styles.presentation}>
              <Text style={text.body}>{presentation.shortName}</Text>
              <Text style={text.small}>
                {[`Caja × ${presentation.unitsPerBox}`, presentation.packaging].filter(Boolean).join(" · ")}
              </Text>
              <Text style={text.small}>Ref. {presentation.reference}</Text>
            </View>
          ))}
        </View>
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  page: { padding: space["4"], gap: space["4"], backgroundColor: colors.bg },
  // En la tablet horizontal, imagen a la izquierda y datos a la derecha; en el celular, una columna
  layout: { flexDirection: "row", flexWrap: "wrap", gap: space["6"] },
  imageColumn: { flexGrow: 1, flexBasis: 280, maxWidth: 420 },
  info: { flexGrow: 1, flexBasis: 280, gap: space["3"] },
  presentation: { gap: space["1"], padding: space["3"], borderRadius: radius.md, backgroundColor: colors.surface },
});
