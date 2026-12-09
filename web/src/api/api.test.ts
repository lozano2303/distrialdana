import { describe, expect, it } from "vitest";

import { problemOf, withServerProblems } from "./api";

describe("withServerProblems", () => {
  it("un 500 sin Problem Details dice que falló el servidor, no la conexión", async () => {
    const send = withServerProblems(async () => new Response("", { status: 500 }));

    const response = await send("/api/v1/customers/x");

    expect(response.status).toBe(500);
    expect(await response.json()).toMatchObject({ code: "server_error", title: "Algo falló de nuestro lado" });
  });

  it("deja tal cual un error que ya viene como Problem Details", async () => {
    const body = { status: 503, code: "erp_unavailable", title: "El ERP no responde" };
    const send = withServerProblems(
      async () => new Response(JSON.stringify(body), { status: 503, headers: { "Content-Type": "application/problem+json" } }),
    );

    expect(await (await send("/x")).json()).toEqual(body);
  });

  it("sin red sigue siendo un problema de conexión", () => {
    expect(problemOf(new TypeError("Failed to fetch")).code).toBe("network_error");
  });
});
