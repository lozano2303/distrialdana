import { QueryClient } from "@tanstack/react-query";
import { describe, expect, it } from "vitest";

import { refreshFor } from "./liveRefresh";

/** Lo que queda por volver a pedir cuando llega ese aviso. */
function stale(type: string, keys: string[][]) {
  const client = new QueryClient();
  for (const key of keys) client.setQueryData(key, {});
  refreshFor(client, type);
  return keys.filter((key) => client.getQueryState(key)?.isInvalidated).map((key) => key.join("/"));
}

describe("refreshFor: la suspensión de reservas (HU-CUS-003)", () => {
  const keys = [
    ["customers", "my-registration"],
    ["quotes", "cart"],
    ["customers", "customer", "1"],
    ["customers", "incidents", "1"],
    ["customers", "suspensions", "1"],
  ];

  it("al levantarla, el cliente vuelve a pedir el carrito y Mi negocio", () => {
    expect(stale("customer_reservations_restored", keys)).toEqual(["customers/my-registration", "quotes/cart"]);
  });

  it("al suspender, el administrador vuelve a pedir la ficha, los casos y las suspensiones", () => {
    expect(stale("customer_reservations_suspended", keys)).toEqual(["customers/customer/1", "customers/incidents/1", "customers/suspensions/1"]);
  });
});
