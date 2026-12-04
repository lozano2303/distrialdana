// Descargas (HU-CAT-005) llega cuando exista GET /catalog/offline/changes en el backend (12-ux-ui/navigation-map.md).
import { Text } from "react-native";

import { text } from "../../ui/theme";
import { Notice, Screen } from "../../ui/ui";

export default function DownloadsScreen() {
  return (
    <Screen>
      <Text accessibilityRole="header" style={text.h1}>
        Descargas
      </Text>
      <Notice>Pronto podrás descargar el catálogo para verlo sin internet y actualizar solo lo que cambió.</Notice>
    </Screen>
  );
}
