import { screen } from "@testing-library/react-native";

import { renderApp, serve } from "../fakeServer";

// Descargas (HU-CAT-005) llega con GET /catalog/offline/changes; mientras tanto, la pestaña lo dice.

it("Descargas dice que llega pronto", async () => {
  await serve();
  await renderApp("/downloads");

  expect(await screen.findByText(/Pronto podrás descargar el catálogo/)).toBeTruthy();
});
