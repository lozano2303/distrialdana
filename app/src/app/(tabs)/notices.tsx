// Avisos (HU-NOT-001) llega en un PR aparte, con las mismas rutas de 03-notifications que usa la web.
import { Text } from "react-native";

import { text } from "../../ui/theme";
import { Notice, Screen } from "../../ui/ui";

export default function NoticesScreen() {
  return (
    <Screen>
      <Text accessibilityRole="header" style={text.h1}>
        Avisos
      </Text>
      <Notice>Pronto verás aquí tus avisos. Mientras tanto, están en la web.</Notice>
    </Screen>
  );
}
