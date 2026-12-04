import { act, render, screen } from "@testing-library/react-native";

import { setNetwork } from "../test/network";
import { ConnectionBanner } from "./ConnectionBanner";

// Banner fijo sin conexión (12-ux-ui/interaction-patterns.md#sin-internet-app-de-campo).

it("con red no muestra nada", async () => {
  await render(<ConnectionBanner />);

  expect(screen.queryByText(/Sin conexión/)).toBeNull();
});

it("sin red aparece y se va cuando vuelve", async () => {
  await render(<ConnectionBanner />);

  await act(async () => setNetwork(false));
  expect(screen.getByText(/Sin conexión/)).toBeTruthy();

  await act(async () => setNetwork(true));
  expect(screen.queryByText(/Sin conexión/)).toBeNull();
});
