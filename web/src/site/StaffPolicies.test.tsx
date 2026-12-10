import { screen, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { admin, customer, renderAt, serve } from "../test/fakeServer";
import { staffPolicies } from "./policies";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

// D3 de las pruebas E2E: dos políticas son solo para el personal con sesión
describe("Políticas del personal", () => {
  afterEach(() => vi.unstubAllGlobals());

  const internal = staffPolicies[0]!;

  it("una cuenta del personal las ve en /politicas, en Nosotros y por enlace directo", async () => {
    serve(undefined, { me: admin });
    renderAt("/politicas");

    const region = within(await screen.findByRole("region", { name: "Políticas internas" }));
    expect(region.getAllByRole("link")).toHaveLength(staffPolicies.length);
    // El pie sigue con las públicas
    expect(within(screen.getByRole("contentinfo")).queryByRole("link", { name: new RegExp(internal.short) })).not.toBeInTheDocument();

    renderAt(`/politicas/${internal.slug}`);
    expect(await screen.findByRole("heading", { level: 1, name: internal.title })).toBeInTheDocument();
  });

  it("un cliente no las ve y por enlace directo no abren", async () => {
    serve(undefined, { me: customer });
    renderAt(`/politicas/${internal.slug}`);

    expect(await screen.findByRole("heading", { level: 1, name: "No encontramos esta página" })).toBeInTheDocument();
  });

  it("sin sesión tampoco abren por enlace directo", async () => {
    serve(undefined, { signedIn: false });
    renderAt(`/politicas/${internal.slug}`);

    expect(await screen.findByRole("heading", { level: 1, name: "No encontramos esta página" })).toBeInTheDocument();
  });

  it("en Nosotros el personal ve también las internas", async () => {
    serve(undefined, { me: admin });
    renderAt("/nosotros");

    const heading = await screen.findByRole("heading", { level: 3, name: "Políticas corporativas" });
    expect(await within(heading.parentElement!).findByRole("link", { name: new RegExp(internal.title) })).toBeInTheDocument();
  });
});
