// Descargas (HU-CAT-005): el catálogo guardado en la tablet y cómo actualizarlo. Los estados y los textos son los de
// 12-ux-ui/navigation-map.md#app-de-campo; sin internet, el botón se deshabilita con la razón (interaction-patterns.md).
import { StyleSheet, Text, View } from "react-native";

import { shortDate, shortDateTime, useOfflineCatalog, type DownloadState } from "../../offline/OfflineCatalog";
import { useOnline } from "../../ui/ConnectionBanner";
import { colors, radius, space, text } from "../../ui/theme";
import { Button, Loading, Notice, Screen } from "../../ui/ui";

export default function DownloadsScreen() {
  const { state, download, reload } = useOfflineCatalog();
  const online = useOnline();

  return (
    <Screen>
      <Text accessibilityRole="header" style={text.h1}>
        Descargas
      </Text>
      <Status state={state} />
      {state.status === "failed" ? (
        <Button label="Reintentar" onPress={() => void reload()} variant="secondary" />
      ) : (
        <Action download={download} online={online} state={state} />
      )}
    </Screen>
  );
}

function Status({ state }: { state: DownloadState }) {
  switch (state.status) {
    case "loading":
      return <Loading />;
    case "failed":
      return (
        <Notice tone="error">
          No pudimos leer el catálogo guardado en este dispositivo. Mientras tanto, el catálogo usa internet.
        </Notice>
      );
    case "none":
      return <Text style={text.body}>Descarga el catálogo para verlo sin internet. Mejor con Wi-Fi.</Text>;
    case "downloading":
      return (
        <View accessibilityLiveRegion="polite" style={styles.card}>
          <Text style={text.h3}>Descargando…</Text>
          <Text style={text.body}>
            {state.progress?.step === "images"
              ? `Imágenes: ${state.progress.done} de ${state.progress.total}`
              : `Datos: ${state.progress?.done ?? 0} cambios`}
          </Text>
        </View>
      );
    case "interrupted":
      return (
        <Notice tone="warning">
          {state.updatedAt
            ? `La descarga se interrumpió. Sigue usando el catálogo del ${shortDate(state.updatedAt)}.`
            : "La descarga se interrumpió."}
        </Notice>
      );
    case "ready":
      return (
        <View style={styles.card}>
          <Text style={text.h3}>Catálogo del {shortDateTime(state.updatedAt)}</Text>
          <Text style={text.body}>
            {state.products === 1 ? "1 producto" : `${state.products} productos`} · {megabytes(state.bytes)}
          </Text>
          {state.missingImages > 0 ? (
            <Text style={text.small}>
              {state.missingImages === 1 ? "Falta 1 imagen." : `Faltan ${state.missingImages} imágenes.`}
            </Text>
          ) : null}
        </View>
      );
  }
}

function Action({ state, online, download }: { state: DownloadState; online: boolean; download: () => Promise<void> }) {
  if (state.status === "loading" || state.status === "downloading" || state.status === "failed") return null;
  const label =
    state.status === "ready" && state.missingImages > 0
      ? "Reintentar"
      : { none: "Descargar catálogo", interrupted: "Reintentar", ready: "Actualizar" }[state.status];
  return (
    <View style={styles.action}>
      {online ? null : (
        <Text style={text.small}>
          {state.status === "none" ? "Para descargar el catálogo necesitas internet." : "Para actualizar necesitas internet."}
        </Text>
      )}
      <Button disabled={!online} label={label} onPress={() => void download()} />
    </View>
  );
}

/** "12,4 MB" */
function megabytes(bytes: number): string {
  return `${(bytes / 1_000_000).toFixed(1).replace(".", ",")} MB`;
}

const styles = StyleSheet.create({
  card: { gap: space["2"], padding: space["4"], borderRadius: radius.lg, backgroundColor: colors.surface },
  action: { gap: space["2"] },
});
