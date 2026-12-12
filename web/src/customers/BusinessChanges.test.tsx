import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { json, renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const MINE = "/api/v1/customers/me/business-registration";
const pathOf = (request: Request) => new URL(request.url).pathname;

const coverage = {
  items: [
    {
      agencyId: 1,
      name: "Agencia Centro",
      municipalityName: "Neiva",
      departmentName: "Huila",
      isHeadquarters: true,
      municipalities: [{ municipalityId: 1, name: "Neiva", departmentName: "Huila" }],
    },
  ],
};
const neiva = { municipalityId: 1, daneCode: "41001", name: "Neiva", departmentName: "Huila", agencyId: 1, agencyName: "Agencia Centro" };

const branch = (branchId: number, address: string, more = {}) => ({
  branchId,
  address,
  neighborhood: "Centro",
  municipalityId: 1,
  latitude: 2.9273,
  longitude: -75.2819,
  customerId: `0190a000-0000-7000-8000-0000000000e${branchId}`,
  agencyId: 1,
  canReserve: true,
  disabled: false,
  disabledReason: null,
  ...more,
});

type Change = Record<string, unknown> & { changeId: string; status: string };
const change = (changeId: string, changeType: string, more = {}): Change => ({
  changeId,
  changeType,
  status: "in_review",
  createdAt: "2026-12-12T15:00:00Z",
  ...more,
});

const requested = (address: string, more = {}) => ({
  address,
  neighborhood: "Centro",
  municipalityId: 1,
  latitude: 2.9273,
  longitude: -75.2819,
  ...more,
});

const problem = (status: number, code: string, title: string, detail: string) => json(status, { status, code, title, detail });

/** Un negocio aprobado con dos sucursales que guarda lo que le piden, como la API. */
function business(changes: Change[] = [], answer?: (request: Request) => Response | undefined) {
  let current = {
    registrationId: "0190a000-0000-7000-8000-0000000000r1",
    status: "approved",
    businessName: "Tienda de Ejemplo",
    documentType: "NIT",
    taxId: "900111222-3",
    legalName: "Comercializadora de Ejemplo",
    phone: "3000000000",
    email: "tienda@example.com",
    quickReviewRequested: false,
    reviewNote: null,
    branches: [branch(1, "Calle 1 # 2-3"), branch(2, "Carrera 5 # 6-7")],
    changes,
    createdAt: "2026-12-05T15:00:00Z",
  };
  return serve(async (request) => {
    const path = pathOf(request);
    const own = answer?.(request);
    if (own) return own;
    if (path === "/api/v1/locations/coverage") return json(200, coverage);
    if (path === "/api/v1/locations/municipalities") {
      return json(200, { items: [neiva], page: { number: 0, size: 8, totalElements: 1, totalPages: 1 } });
    }
    if (path === `${MINE}/contact`) {
      current = { ...current, ...(await request.clone().json()) };
      return json(200, current);
    }
    if (path === `${MINE}/changes`) {
      const created = { ...change(`c${current.changes.length + 1}`, ""), ...(await request.clone().json()) };
      current = { ...current, changes: [...current.changes.filter((item) => item.status === "in_review"), created] };
      return json(201, created);
    }
    const cancelled = /\/changes\/([^/]+)\/cancel$/.exec(path);
    if (cancelled) {
      current = { ...current, changes: current.changes.filter((item) => item.changeId !== cancelled[1]) };
      return json(204, null);
    }
    if (path === MINE) return json(200, current);
  });
}

const info = () => screen.findByRole("region", { name: "Información principal" });
const branches = () => screen.findByRole("region", { name: /^Sucursales/ });
const bodies = (calls: Request[], path: string) =>
  Promise.all(calls.filter((request) => request.method !== "GET" && pathOf(request) === path).map((request) => request.json()));

async function retype(field: HTMLElement, text: string) {
  await userEvent.clear(field);
  await userEvent.type(field, text);
}

describe("Cambios de mi negocio (HU-CUS-005)", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("el teléfono queda de una vez y el nombre pasa a revisión", async () => {
    const calls = business();
    renderAt("/mi-negocio");
    const section = await info();
    await userEvent.click(within(section).getByRole("button", { name: "Editar" }));
    expect(within(section).getAllByText("Se revisa antes de aplicarse.")).toHaveLength(2);
    await retype(within(section).getByLabelText("Nombre del negocio"), "Tienda Nueva");
    await retype(within(section).getByLabelText("Teléfono del negocio"), "3101112233");
    await userEvent.click(within(section).getByRole("button", { name: "Guardar" }));

    expect(await within(section).findByText("Actualizamos tu teléfono. El nombre quedó en revisión.")).toBeInTheDocument();
    expect(within(section).getByText("3101112233")).toBeInTheDocument();
    // Mientras tanto manda el nombre anterior
    expect(within(section).getByText("Tienda de Ejemplo")).toBeInTheDocument();
    expect(within(section).getByText("En revisión: nombre Tienda Nueva")).toBeInTheDocument();
    expect(within(section).getByText(/Mientras tanto, seguimos usando los datos anteriores/)).toBeInTheDocument();
    expect(within(section).queryByRole("button", { name: "Editar" })).not.toBeInTheDocument();
    expect(await bodies(calls, `${MINE}/contact`)).toEqual([{ phone: "3101112233", email: "tienda@example.com" }]);
    expect(await bodies(calls, `${MINE}/changes`)).toEqual([
      { changeType: "main_info", mainInfo: { legalName: "Comercializadora de Ejemplo", businessName: "Tienda Nueva" } },
    ]);
  });

  it("si el nombre no se pudo pedir, el teléfono sí quedó y no se vuelve a enviar", async () => {
    let fail = true;
    const calls = business([], (request) => {
      if (fail && pathOf(request) === `${MINE}/changes`) {
        fail = false;
        return problem(429, "too_many_requests", "Demasiados intentos", "Espera un momento.");
      }
    });
    renderAt("/mi-negocio");
    const section = await info();
    await userEvent.click(within(section).getByRole("button", { name: "Editar" }));
    await retype(within(section).getByLabelText("Razón social"), "Comercializadora Nueva");
    await retype(within(section).getByLabelText("Teléfono del negocio"), "3101112233");
    await userEvent.click(within(section).getByRole("button", { name: "Guardar" }));

    expect(await within(section).findByText("Demasiados intentos")).toBeInTheDocument();
    expect(within(section).getByText("Actualizamos tu teléfono.")).toBeInTheDocument();
    expect(within(section).getByLabelText("Razón social")).toHaveValue("Comercializadora Nueva");

    await userEvent.click(within(section).getByRole("button", { name: "Guardar" }));
    expect(await within(section).findByText("La razón social quedó en revisión.")).toBeInTheDocument();
    expect(await bodies(calls, `${MINE}/contact`)).toHaveLength(1);
  });

  it("pide el cambio de una sucursal y lo cancela", async () => {
    const calls = business();
    renderAt("/mi-negocio");
    const section = await branches();
    await userEvent.click(within(section).getByRole("button", { name: "Editar la sucursal Calle 1 # 2-3" }));
    const address = within(section).getByLabelText("Dirección");
    expect(address).toHaveFocus();
    expect(address).toHaveValue("Calle 1 # 2-3");
    expect(await within(section).findByText("Neiva, Huila", { selector: "strong" })).toBeInTheDocument();
    await retype(address, "Calle 4 # 5-6");
    // La ubicación guardada es la de antes: el domiciliario llegaría al sitio viejo
    expect(within(section).getByText(/La ubicación guardada es la de antes/)).toBeInTheDocument();
    await userEvent.click(within(section).getByRole("button", { name: "Quitar la ubicación" }));
    await userEvent.click(within(section).getByRole("button", { name: "Enviar para revisión" }));

    expect(await within(section).findByText("En revisión: dirección Calle 4 # 5-6, sin ubicación")).toBeInTheDocument();
    expect(within(section).getByRole("button", { name: /Calle 1 # 2-3.*En revisión/ })).toBeInTheDocument();
    expect(within(section).queryByRole("button", { name: "Editar la sucursal Calle 1 # 2-3" })).not.toBeInTheDocument();
    expect(document.activeElement).toHaveTextContent(/^En revisión: dirección/);
    expect(await bodies(calls, `${MINE}/changes`)).toEqual([
      { changeType: "branch_update", branchId: 1, branch: requested("Calle 4 # 5-6", { latitude: null, longitude: null }) },
    ]);

    await userEvent.click(within(section).getByRole("button", { name: "Cancelar cambio" }));
    expect(await within(section).findByText("Cancelaste el cambio.")).toBeInTheDocument();
    expect(within(section).queryByText(/En revisión/)).not.toBeInTheDocument();
    expect(within(section).getByRole("button", { name: "Editar la sucursal Calle 1 # 2-3" })).toHaveFocus();
  });

  it("sin cambiar nada de la sucursal no envía nada", async () => {
    const calls = business();
    renderAt("/mi-negocio");
    const section = await branches();
    await userEvent.click(within(section).getByRole("button", { name: "Editar la sucursal Calle 1 # 2-3" }));
    await userEvent.click(within(section).getByRole("button", { name: "Enviar para revisión" }));
    await waitFor(() => expect(within(section).queryByLabelText("Dirección")).not.toBeInTheDocument());
    expect(calls.filter((request) => request.method === "POST" && pathOf(request).startsWith(MINE))).toHaveLength(0);
  });

  it("agrega una sucursal y la ve en revisión, sin contarla todavía", async () => {
    const calls = business();
    renderAt("/mi-negocio");
    const section = await branches();
    await userEvent.click(within(section).getByRole("button", { name: "Agregar sucursal" }));
    await userEvent.click(within(section).getByRole("button", { name: "Enviar para revisión" }));
    expect(await within(section).findByText("Escribe la dirección.")).toBeInTheDocument();
    expect(within(section).getByText("Busca y elige el municipio.")).toBeInTheDocument();

    await userEvent.type(within(section).getByLabelText("Dirección"), "Calle 10 # 1-1");
    await userEvent.type(within(section).getByLabelText("Municipio de la sucursal"), "neiva");
    await userEvent.click(await within(section).findByRole("button", { name: "Elegir Neiva, Huila" }));
    await userEvent.click(within(section).getByRole("button", { name: "Enviar para revisión" }));

    expect(await within(section).findByText(/Te avisamos cuando puedas pedir desde ella/)).toBeInTheDocument();
    expect(within(section).getByRole("heading", { name: "Sucursales (2)" })).toBeInTheDocument();
    expect(await bodies(calls, `${MINE}/changes`)).toEqual([
      {
        changeType: "new_branch",
        branch: { address: "Calle 10 # 1-1", neighborhood: null, municipalityId: 1, latitude: null, longitude: null },
      },
    ]);
    // Puede pedir otra mientras tanto
    expect(within(section).getByRole("button", { name: "Agregar sucursal" })).toBeInTheDocument();
  });

  it("un rechazo muestra el motivo y deja pedir otro", async () => {
    business([
      change("c1", "main_info", {
        status: "rejected",
        mainInfo: { legalName: "Otra", businessName: "Otra" },
        reviewNote: "No coincide con el RUT",
      }),
      change("c2", "branch_update", { status: "rejected", branchId: 2, branch: requested("Calle 9"), reviewNote: "Esa dirección no existe" }),
      change("c3", "new_branch", { status: "rejected", branch: requested("Calle 10 # 1-1"), reviewNote: "Queda fuera de la ruta" }),
    ]);
    renderAt("/mi-negocio");
    const main = await info();
    expect(within(main).getByText(/No coincide con el RUT/)).toBeInTheDocument();
    expect(within(main).getByRole("button", { name: "Editar" })).toBeInTheDocument();

    const items = within(await branches()).getAllByRole("listitem");
    // Aunque la sucursal esté cerrada
    expect(items[1]).toHaveTextContent(/Carrera 5 # 6-7.*Esa dirección no existe/);
    expect(items[2]).toHaveTextContent(/Calle 10 # 1-1.*No aprobada.*Queda fuera de la ruta/);
  });

  it("si ya lo revisaron mientras cancelaba, lo dice y muestra lo que hay", async () => {
    let reviewed = false;
    business([change("c1", "main_info", { mainInfo: { legalName: "Comercializadora de Ejemplo", businessName: "Tienda Nueva" } })], (request) => {
      if (pathOf(request).endsWith("/cancel")) {
        reviewed = true;
        return problem(409, "change_not_open", "Ese cambio ya no está en revisión", "Vuelve a cargar la página.");
      }
      if (reviewed && pathOf(request) === MINE) {
        return json(200, {
          registrationId: "r1",
          status: "approved",
          businessName: "Tienda Nueva",
          documentType: "NIT",
          taxId: "900111222-3",
          legalName: "Comercializadora de Ejemplo",
          phone: "3000000000",
          email: "tienda@example.com",
          quickReviewRequested: false,
          branches: [branch(1, "Calle 1 # 2-3")],
          changes: [],
          createdAt: "2026-12-05T15:00:00Z",
        });
      }
    });
    renderAt("/mi-negocio");
    const section = await info();
    await userEvent.click(within(section).getByRole("button", { name: "Cancelar cambio" }));
    expect(await within(section).findByText("Ya habíamos revisado ese cambio. Estos son tus datos de ahora.")).toBeInTheDocument();
    expect(within(section).getByText("Tienda Nueva")).toBeInTheDocument();
  });

  it("si no se pudo cancelar, lo dice y el cambio sigue en revisión", async () => {
    business([change("c1", "new_branch", { branch: requested("Calle 10 # 1-1") })], (request) =>
      pathOf(request).endsWith("/cancel") ? problem(500, "internal_error", "Algo falló", "Intenta otra vez.") : undefined,
    );
    renderAt("/mi-negocio");
    const section = await branches();
    await userEvent.click(within(section).getByRole("button", { name: "Cancelar solicitud" }));
    expect(await within(section).findByText("Intenta otra vez.")).toBeInTheDocument();
    expect(within(section).getByRole("button", { name: "Cancelar solicitud" })).toBeEnabled();
  });

  it("una sucursal deshabilitada no se edita", async () => {
    business([], (request) =>
      pathOf(request) === MINE
        ? json(200, {
            registrationId: "r1",
            status: "approved",
            businessName: "Tienda de Ejemplo",
            quickReviewRequested: false,
            branches: [branch(1, "Calle 1 # 2-3", { disabled: true, disabledReason: "Cerró", canReserve: false })],
            createdAt: "2026-12-05T15:00:00Z",
          })
        : undefined,
    );
    renderAt("/mi-negocio");
    const section = await branches();
    expect(within(section).queryByRole("button", { name: /^Editar/ })).not.toBeInTheDocument();
    expect(within(section).getByRole("button", { name: "Agregar sucursal" })).toBeInTheDocument();
  });
});
