import { cleanup, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { admin, json, renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const API = "/api/v1/customers";
const pathOf = (request: Request) => new URL(request.url).pathname;

const neiva = { municipalityId: 1, daneCode: "41001", name: "Neiva", departmentName: "Huila", agencyId: 1, agencyName: "Agencia Centro" };
const coverage = {
  items: [{ agencyId: 1, name: "Agencia Centro", municipalityName: "Neiva", departmentName: "Huila", isHeadquarters: true, municipalities: [{ municipalityId: 1, name: "Neiva", departmentName: "Huila" }] }],
};

const registrationId = "0190a000-0000-7000-8000-0000000000r1";
const erpId = "0190a000-0000-7000-8000-0000000000e1";

const mine = {
  registrationId,
  status: "pending",
  businessName: "Tienda de Ejemplo",
  documentType: "NIT",
  taxId: "900111222-3",
  legalName: "Comercializadora de Ejemplo",
  phone: "3000000000",
  email: "tienda@example.com",
  quickReviewRequested: false,
  reviewNote: null,
  branches: [{ branchId: 7, address: "Calle 1 # 2-3", neighborhood: "Centro", municipalityId: 1, latitude: null, longitude: null, customerId: null, agencyId: null, canReserve: false }],
  createdAt: "2026-12-05T15:00:00Z",
};

const erpCustomer = {
  customerId: erpId,
  erpCode: "C-00123",
  businessName: "Tienda Vieja",
  taxId: "900111222-3",
  agencyId: 1,
  municipalityId: 1,
  address: "Carrera 9 # 9-9",
  latitude: null,
  longitude: null,
  active: true,
  deliveryRejections: 0,
  falseOrders: 0,
  reservationsSuspended: false,
};

const review = (status: string, erpCustomers = [erpCustomer]) => ({
  registrationId,
  status,
  version: 0,
  documentType: "NIT",
  taxId: "900111222-3",
  legalName: "Comercializadora de Ejemplo",
  businessName: "Tienda de Ejemplo",
  phone: "3000000000",
  email: "tienda@example.com",
  branches: [mine.branches[0]],
  quickReviewRequested: true,
  documentHasApprovedAccount: false,
  erpCustomers,
  branchReviews: [
    {
      branchId: 7,
      branch: { address: "Calle 1 # 2-3", neighborhood: "Centro", municipalityId: 1, latitude: null, longitude: null },
      suggestedCustomerId: erpCustomers.length ? erpId : null,
      changedFields: erpCustomers.length ? ["address", "neighborhood", "phone"] : [],
    },
  ],
  createdAt: "2026-12-05T15:00:00Z",
});

const advisor = { ...admin, roles: ["sales_advisor"] };
const billing = { ...admin, roles: ["billing"] };

function shared(request: Request) {
  const url = new URL(request.url);
  if (url.pathname === "/api/v1/locations/coverage") return json(200, coverage);
  if (url.pathname === "/api/v1/locations/municipalities") {
    return json(200, { items: [neiva], page: { number: 0, size: 8, totalElements: 1, totalPages: 1 } });
  }
}

describe("Mi negocio", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("el cliente registra su negocio desde cero y pide la verificación rápida", async () => {
    let current: unknown = null;
    const calls = serve((request) => {
      const own = shared(request);
      if (own) return own;
      if (pathOf(request) === `${API}/me/business-registration` && request.method === "GET") {
        return current ? json(200, current) : json(404, { code: "registration_not_found", status: 404, title: "Sin registro" });
      }
      if (pathOf(request) === `${API}/me/business-registration` && request.method === "POST") {
        current = mine;
        return json(201, mine);
      }
      if (pathOf(request) === `${API}/me/business-registration/quick-review`) {
        current = { ...mine, quickReviewRequested: true };
        return json(204, null);
      }
    });
    renderAt("/mi-negocio");

    await userEvent.type(await screen.findByLabelText("Número de documento"), "900111222-3");
    await userEvent.type(screen.getByLabelText("Razón social"), "Comercializadora de Ejemplo");
    await userEvent.type(screen.getByLabelText("Nombre del negocio"), "Tienda de Ejemplo");
    await userEvent.type(screen.getByLabelText("Teléfono del negocio"), "3000000000");
    await userEvent.type(screen.getByLabelText("Correo del negocio"), "tienda@example.com");
    await userEvent.type(screen.getByLabelText("Dirección"), "Calle 1 # 2-3");
    await userEvent.type(screen.getByLabelText("Municipio de la sucursal 1"), "neiva");
    await userEvent.click(await screen.findByRole("button", { name: "Elegir Neiva, Huila" }));
    await userEvent.click(screen.getByRole("button", { name: "Enviar para revisión" }));

    expect(await screen.findByText("En revisión")).toBeInTheDocument();
    const post = calls.find((request) => request.method === "POST" && pathOf(request) === `${API}/me/business-registration`);
    expect(await post?.json()).toEqual({
      documentType: "NIT",
      taxId: "900111222-3",
      legalName: "Comercializadora de Ejemplo",
      businessName: "Tienda de Ejemplo",
      phone: "3000000000",
      email: "tienda@example.com",
      branches: [{ address: "Calle 1 # 2-3", neighborhood: null, municipalityId: 1, latitude: null, longitude: null }],
    });

    await userEvent.click(screen.getByRole("button", { name: "Pedir verificación rápida" }));
    expect(await screen.findByText(/Pediste la verificación rápida/)).toBeInTheDocument();
  });

  it("después de ver Contacto, Mi negocio sigue mostrando el municipio de cada sucursal", async () => {
    const calls = serve((request) => shared(request) ?? (pathOf(request) === `${API}/me/business-registration` ? json(200, mine) : undefined));
    const router = renderAt("/contacto");
    // Contacto y Mi negocio leen la misma cobertura: la segunda pantalla no puede romperse con lo que dejó la primera
    await vi.waitFor(() => expect(calls.some((request) => pathOf(request) === "/api/v1/locations/coverage")).toBe(true));
    await new Promise((resolve) => setTimeout(resolve, 50));

    await router.navigate("/mi-negocio");

    expect(await screen.findByText((_, element) => element?.tagName === "LI" && /Calle 1 # 2-3, Centro · Neiva/.test(element.textContent ?? ""))).toBeInTheDocument();
  });

  it("una sucursal deshabilitada va al final, con el motivo", async () => {
    const [first] = mine.branches;
    const branches = [
      { ...first, branchId: 7, disabled: true, disabledReason: "La tienda cerró" },
      { ...first, branchId: 8, address: "Carrera 5 # 6-7", canReserve: true, disabled: false, disabledReason: null },
    ];
    serve((request) => shared(request) ?? (pathOf(request) === `${API}/me/business-registration` ? json(200, { ...mine, status: "approved", branches }) : undefined));
    renderAt("/mi-negocio");

    const items = within(await screen.findByRole("region", { name: "Sucursales (2)" })).getAllByRole("listitem");
    expect(items[0]).toHaveTextContent("Carrera 5 # 6-7");
    expect(items[1]).toHaveTextContent(/Calle 1 # 2-3.*Deshabilitada.*Motivo: La tienda cerró/);
    expect(items[1]).not.toHaveTextContent("Por ahora no puede reservar");
    expect(screen.getByText("¿Cerraste una sucursal? Escríbele a tu asesor.")).toBeInTheDocument();
  });

  const approved = { ...mine, status: "approved", branches: [{ ...mine.branches[0], customerId: erpId, agencyId: 1, canReserve: true, disabled: false, disabledReason: null }] };

  /** Un negocio aprobado que guarda el contacto que le mandan. */
  function approvedBusiness(contactResponse?: () => Response) {
    let current = approved;
    return async (request: Request) => {
      const path = pathOf(request);
      if (path === `${API}/me/business-registration/contact`) {
        if (contactResponse) return contactResponse();
        current = { ...current, ...(await request.clone().json()) };
        return json(200, current);
      }
      return shared(request) ?? (path === `${API}/me/business-registration` ? json(200, current) : undefined);
    };
  }

  it("ve todo lo que registró, con la primera sucursal abierta y las demás cerradas", async () => {
    const branches = [
      { ...approved.branches[0], latitude: 2.9273, longitude: -75.2819 },
      { ...approved.branches[0], branchId: 8, address: "Carrera 5 # 6-7", neighborhood: null },
    ];
    serve((request) => shared(request) ?? (pathOf(request) === `${API}/me/business-registration` ? json(200, { ...approved, branches }) : undefined));
    renderAt("/mi-negocio");

    const info = await screen.findByRole("region", { name: "Información principal" });
    for (const text of ["NIT 900111222-3", "Comercializadora de Ejemplo", "Tienda de Ejemplo", "3000000000", "tienda@example.com"]) {
      expect(within(info).getByText(text)).toBeInTheDocument();
    }
    const first = screen.getByRole("button", { name: /^Calle 1 # 2-3/ });
    const second = screen.getByRole("button", { name: /^Carrera 5 # 6-7/ });
    expect(first).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByText("Guardada")).toBeInTheDocument();
    expect(second).toHaveAttribute("aria-expanded", "false");
    expect(screen.queryByText("Sin guardar")).not.toBeInTheDocument();

    await userEvent.click(second);
    expect(second).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByText("Sin guardar")).toBeInTheDocument();
    await userEvent.click(first);
    expect(first).toHaveAttribute("aria-expanded", "false");
  });

  it("mientras lo revisan ve lo que envió, pero no lo cambia", async () => {
    serve((request) => shared(request) ?? (pathOf(request) === `${API}/me/business-registration` ? json(200, mine) : undefined));
    renderAt("/mi-negocio");
    const info = await screen.findByRole("region", { name: "Información principal" });
    expect(within(info).getByText("3000000000")).toBeInTheDocument();
    expect(within(info).queryByRole("button", { name: "Editar" })).not.toBeInTheDocument();
  });

  it("cambia el teléfono al instante; el documento no se edita", async () => {
    const calls = serve(approvedBusiness());
    renderAt("/mi-negocio");

    const info = await screen.findByRole("region", { name: "Información principal" });
    await userEvent.click(within(info).getByRole("button", { name: "Editar" }));
    const phone = within(info).getByLabelText("Teléfono del negocio");
    expect(within(info).getByLabelText("Razón social")).toHaveFocus();
    // CA5: el documento se ve, pero no se escribe
    expect(within(info).getByText("NIT 900111222-3")).toBeInTheDocument();
    expect(within(info).getAllByRole("textbox")).toHaveLength(4);
    expect(within(info).getByText(/El documento no se cambia aquí. Si está mal, escríbele a tu asesor/)).toBeInTheDocument();

    await userEvent.clear(phone);
    await userEvent.type(phone, "123");
    await userEvent.click(within(info).getByRole("button", { name: "Guardar" }));
    expect(await within(info).findByText(/El teléfono no es válido/)).toBeInTheDocument();

    await userEvent.clear(phone);
    await userEvent.type(phone, "310 111 2233");
    await userEvent.click(within(info).getByRole("button", { name: "Guardar" }));

    expect(await within(info).findByText("Actualizamos tu teléfono.")).toBeInTheDocument();
    expect(within(info).getByText("310 111 2233")).toBeInTheDocument();
    expect(within(info).getByRole("button", { name: "Editar" })).toHaveFocus();
    const puts = calls.filter((request) => request.method === "PUT");
    expect(puts).toHaveLength(1);
    expect(await puts[0].json()).toEqual({ phone: "310 111 2233", email: "tienda@example.com" });
  });

  it("sin cambios no envía nada, y Cancelar deja lo que estaba", async () => {
    const calls = serve(approvedBusiness());
    renderAt("/mi-negocio");
    const info = await screen.findByRole("region", { name: "Información principal" });

    await userEvent.click(within(info).getByRole("button", { name: "Editar" }));
    await userEvent.click(within(info).getByRole("button", { name: "Guardar" }));
    expect(await within(info).findByRole("button", { name: "Editar" })).toBeInTheDocument();

    await userEvent.click(within(info).getByRole("button", { name: "Editar" }));
    await userEvent.type(within(info).getByLabelText("Correo del negocio"), ".co");
    await userEvent.click(within(info).getByRole("button", { name: "Cancelar" }));
    expect(within(info).getByText("tienda@example.com")).toBeInTheDocument();
    expect(calls.some((request) => request.method === "PUT")).toBe(false);
  });

  it("si la API no lo acepta, muestra por qué y no pierde lo escrito", async () => {
    serve(approvedBusiness(() => json(429, { code: "too_many_requests", status: 429, title: "Demasiados cambios", detail: "Espera un momento." })));
    renderAt("/mi-negocio");
    const info = await screen.findByRole("region", { name: "Información principal" });
    await userEvent.click(within(info).getByRole("button", { name: "Editar" }));
    const phone = within(info).getByLabelText("Teléfono del negocio");
    await userEvent.clear(phone);
    await userEvent.type(phone, "3101112233");
    await userEvent.click(within(info).getByRole("button", { name: "Guardar" }));
    expect(await within(info).findByText("Demasiados cambios")).toBeInTheDocument();
    expect(phone).toHaveValue("3101112233");
  });

  it("con todas las sucursales deshabilitadas no dice que ya puede pedir", async () => {
    const branches = [{ ...mine.branches[0], disabled: true, disabledReason: "La tienda cerró" }];
    serve((request) => shared(request) ?? (pathOf(request) === `${API}/me/business-registration` ? json(200, { ...mine, status: "approved", branches }) : undefined));
    renderAt("/mi-negocio");

    expect(await screen.findByText("No tienes sucursales habilitadas")).toBeInTheDocument();
    expect(screen.queryByText(/Ya puedes armar tu carrito/)).not.toBeInTheDocument();
  });

  it("si ninguna sucursal puede reservar, no dice que ya puede pedir (HU-CUS-003)", async () => {
    const branches = [{ ...mine.branches[0], canReserve: false, disabled: false }];
    serve((request) => shared(request) ?? (pathOf(request) === `${API}/me/business-registration` ? json(200, { ...mine, status: "approved", branches }) : undefined));
    renderAt("/mi-negocio");

    expect(await screen.findByText("Por ahora no puedes apartar cajas. Escríbele a tu asesor.")).toBeInTheDocument();
    expect(screen.queryByText(/Ya puedes armar tu carrito/)).not.toBeInTheDocument();
  });

  it("un rechazo muestra el motivo y deja registrarse otra vez", async () => {
    serve((request) => {
      const own = shared(request);
      if (own) return own;
      if (pathOf(request) === `${API}/me/business-registration`) {
        return json(200, { ...mine, status: "rejected", reviewNote: "El documento no corresponde al negocio" });
      }
    });
    renderAt("/mi-negocio");

    expect(await screen.findByText("El documento no corresponde al negocio")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Registrar mi negocio otra vez" }));
    expect(screen.getByRole("heading", { name: "Datos del negocio" })).toBeInTheDocument();
  });

  it("se ve dentro de Mi cuenta, con el menú para volver a las otras secciones", async () => {
    serve((request) => shared(request) ?? (pathOf(request) === `${API}/me/business-registration` ? json(200, mine) : undefined));
    renderAt("/mi-negocio");

    // Antes se abría sola, sin el menú lateral ni cómo volver (repaso de las pruebas E2E)
    const menu = await screen.findByRole("navigation", { name: "Secciones de mi cuenta" });
    expect(within(menu).getByRole("link", { name: "Mi negocio" })).toHaveAttribute("aria-current", "page");
    expect(within(menu).getByRole("link", { name: "Mis datos" })).toHaveAttribute("href", "/cuenta/datos");
  });

  it("el personal no entra a Mi negocio", async () => {
    serve(shared, { me: advisor });
    renderAt("/mi-negocio");
    expect(await screen.findByRole("heading", { name: "No tienes acceso a esta sección" })).toBeInTheDocument();
  });
});

describe("Revisión de registros", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("el asesor ve la verificación rápida primero y aprueba con la coincidencia ya escogida", async () => {
    let status = "pending";
    const calls = serve(
      (request) => {
        const own = shared(request);
        if (own) return own;
        const path = pathOf(request);
        if (path === `${API}/business-registrations`) {
          return json(200, {
            items: [{ registrationId, status, businessName: "Tienda de Ejemplo", agencyIds: [1], quickReviewRequested: true, hasErpMatch: true, createdAt: "2026-12-05T15:00:00Z" }],
            page: { number: 0, size: 20, totalElements: 1, totalPages: 1 },
          });
        }
        if (path === `${API}/business-registrations/${registrationId}`) return json(200, review(status), { ETag: '"0"' });
        if (path.endsWith("/approve")) {
          status = "approved";
          return json(204, null);
        }
      },
      { me: advisor },
    );
    renderAt("/panel/clientes/registros");

    const row = (await screen.findByRole("link", { name: "Tienda de Ejemplo" })).closest("tr")!;
    expect(within(row).getByText("Verificación rápida")).toBeInTheDocument();
    expect(within(row).getByText("Agencia Centro")).toBeInTheDocument();
    await userEvent.click(within(row).getByRole("link", { name: "Tienda de Ejemplo" }));

    expect(await screen.findByText("Cambia: dirección, barrio, teléfono.")).toBeInTheDocument();
    expect(screen.getByLabelText("Cliente del ERP de la sucursal 1")).toHaveValue(erpId);
    await userEvent.click(screen.getByRole("button", { name: "Aprobar" }));

    expect(await screen.findByText(/Aprobado\. Al cliente le llegó el aviso/)).toBeInTheDocument();
    const approve = calls.find((request) => pathOf(request).endsWith("/approve"));
    expect(approve?.headers.get("If-Match")).toBe('"0"');
    expect(await approve?.json()).toEqual({ branches: [{ branchId: 7, customerId: erpId }] });
  });

  it("si no está en el ERP, el asesor lo pasa a cartera y cartera lo aprueba con el código", async () => {
    let status = "pending";
    const routes = (request: Request) => {
      const own = shared(request);
      if (own) return own;
      const path = pathOf(request);
      if (path === `${API}/business-registrations/${registrationId}`) return json(200, review(status, []), { ETag: `"${status}"` });
      if (path.endsWith("/send-to-credit")) {
        status = "new_customer";
        return json(204, null);
      }
      if (path.endsWith("/approve")) return json(204, null);
    };
    serve(routes, { me: advisor });
    renderAt(`/panel/clientes/registros/${registrationId}`);

    expect(await screen.findByText(/No hay clientes del ERP con este documento/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Pasar a cartera (cliente nuevo)" }));
    expect(await screen.findByText("Lo pasamos a cartera para crearlo en el ERP.")).toBeInTheDocument();
    vi.unstubAllGlobals();

    const calls = serve(routes, { me: billing });
    renderAt(`/panel/clientes/registros/${registrationId}`);
    await userEvent.selectOptions(await screen.findByLabelText("Cliente del ERP de la sucursal 1"), "__new__");
    await userEvent.type(screen.getByLabelText("Código del ERP de la sucursal 1"), "N-777");
    await userEvent.click(screen.getByRole("button", { name: "Aprobar" }));

    expect(await screen.findByText(/Aprobado/)).toBeInTheDocument();
    const approve = calls.find((request) => pathOf(request).endsWith("/approve"));
    expect(approve?.headers.get("If-Match")).toBe('"new_customer"');
    expect(await approve?.json()).toEqual({ branches: [{ branchId: 7, erpCode: "N-777" }] });
  });

  it("rechazar pide el motivo", async () => {
    const calls = serve(
      (request) => {
        const own = shared(request);
        if (own) return own;
        const path = pathOf(request);
        if (path === `${API}/business-registrations/${registrationId}`) return json(200, review("pending"), { ETag: '"0"' });
        if (path.endsWith("/reject")) return json(204, null);
      },
      { me: advisor },
    );
    renderAt(`/panel/clientes/registros/${registrationId}`);

    await userEvent.click(await screen.findByRole("button", { name: "Rechazar" }));
    const confirm = screen.getByRole("button", { name: "Rechazar con este motivo" });
    expect(confirm).toBeDisabled();
    await userEvent.type(screen.getByLabelText("Motivo"), "El documento no corresponde al negocio");
    await userEvent.click(confirm);

    expect(await screen.findByText("Rechazado. Al cliente le llegó el motivo.")).toBeInTheDocument();
    const reject = calls.find((request) => pathOf(request).endsWith("/reject"));
    expect(await reject?.json()).toEqual({ note: "El documento no corresponde al negocio" });
  });
});

describe("Cambios para el ERP", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("cartera marca como cargados los cambios que ve", async () => {
    let pending = true;
    const calls = serve(
      (request) => {
        const path = pathOf(request);
        if (path === `${API}/erp-changes`) {
          const items = pending
            ? [{ changeId: 41, customerId: erpId, erpCode: "C-00123", changeType: "data_update", changes: [{ field: "address", erpValue: "Carrera 9 # 9-9", newValue: "Calle 1 # 2-3" }, { field: "active", erpValue: "true", newValue: "false" }], exportedAt: null, createdAt: "2026-12-05T15:00:00Z" }]
            : [];
          return json(200, { items, page: { number: 0, size: 50, totalElements: items.length, totalPages: 1 } });
        }
        if (path === `${API}/erp-changes/mark-exported`) {
          pending = false;
          return json(204, null);
        }
      },
      { me: billing },
    );
    renderAt("/panel/clientes/cambios-erp");
    // Una sucursal deshabilitada llega como cambio de estado (HU-CUS-007)
    expect(await screen.findByText("Estado: Activo → Inactivo")).toBeInTheDocument();

    expect(await screen.findByText("Dirección: Carrera 9 # 9-9 → Calle 1 # 2-3")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Marcar este cambio como cargado" }));

    expect(await screen.findByText("Marcamos 1 cambio como cargado.")).toBeInTheDocument();
    const mark = calls.find((request) => pathOf(request).endsWith("/mark-exported"));
    expect(await mark?.json()).toEqual({ changeIds: [41] });
  });

  it("un asesor no ve los cambios para el ERP", async () => {
    serve(shared, { me: advisor });
    renderAt("/panel/clientes/cambios-erp");
    expect(await screen.findByRole("heading", { name: "No tienes acceso a esta sección" })).toBeInTheDocument();
  });
});


describe("Clientes", () => {
  afterEach(() => vi.unstubAllGlobals());

  const inactive = { ...erpCustomer, customerId: "0190a000-0000-7000-8000-0000000000e2", erpCode: "C-00456", businessName: "Granero Cerrado", active: false, zone: "Norte" };

  it("el asesor busca un cliente y lo ve con su agencia, municipio, zona y estado", async () => {
    const calls = serve(
      (request) => {
        const url = new URL(request.url);
        if (url.pathname === `${API}/customers`) {
          const items = url.searchParams.get("q") === "granero" ? [inactive] : [{ ...erpCustomer, municipalityName: "Neiva, Huila", zone: "Centro" }, inactive];
          return json(200, { items, page: { number: 0, size: 20, totalElements: items.length, totalPages: 1 } });
        }
        return shared(request);
      },
      { me: advisor },
    );
    renderAt("/panel/clientes");

    const row = (await screen.findByRole("link", { name: "Tienda Vieja" })).closest("tr")!;
    expect(within(row).getByText("C-00123")).toBeInTheDocument();
    expect(within(row).getByText("Agencia Centro")).toBeInTheDocument();
    expect(within(row).getByText("Neiva, Huila · Centro")).toBeInTheDocument();
    // CA2: el inactivo sale marcado
    const closed = screen.getByRole("link", { name: "Granero Cerrado" }).closest("tr")!;
    expect(within(closed).getByText("Inactivo")).toBeInTheDocument();

    await userEvent.type(screen.getByLabelText("Buscar por nombre, código o documento"), "granero");
    await userEvent.click(screen.getByRole("button", { name: "Buscar" }));

    expect(await screen.findByText("1 cliente")).toBeInTheDocument();
    const search = calls.filter((request) => pathOf(request) === `${API}/customers`).at(-1)!;
    expect(new URL(search.url).searchParams.get("q")).toBe("granero");
  });

  it("el detalle es de solo lectura y muestra las incidencias", async () => {
    serve(
      (request) => {
        if (pathOf(request) === `${API}/customers/${erpId}`) {
          return json(200, { ...erpCustomer, reservationsSuspended: true });
        }
        if (pathOf(request) === `${API}/customers/${erpId}/incidents`) return json(200, { items: [], nextCursor: null });
        return shared(request);
      },
      { me: advisor },
    );
    renderAt(`/panel/clientes/${erpId}`);

    expect(await screen.findByRole("heading", { name: "Tienda Vieja" })).toBeInTheDocument();
    expect(screen.getByText(/Los datos vienen del ERP/)).toBeInTheDocument();
    expect(screen.getByText("Reservas suspendidas")).toBeInTheDocument();
    expect(await screen.findByText("Sin incidencias.")).toBeInTheDocument();
    // CA3: no hay cómo cambiarlo
    expect(screen.queryByRole("button", { name: /guardar|editar/i })).not.toBeInTheDocument();
  });

  const ownerId = "0190a000-0000-7000-8000-0000000000c1";
  const ownerUser = { userId: ownerId, email: "tienda@example.com", userType: "customer", status: "active", firstName: "Laura", lastName: "Gómez", roles: ["customer"], lastLoginAt: null, createdAt: "2026-12-05T15:00:00Z" };

  /** La ficha de un cliente con cuenta; lo que cambia queda en el servidor falso. */
  function customerWithAccount({ branchCount = 3, enabledBranchCount = 3, staleOnce = false } = {}) {
    let status = "active";
    let version = 1;
    let stale = staleOnce;
    let branch: Record<string, unknown> = { branchId: 7, disabled: false, disabledReason: null };
    return async (request: Request) => {
      const path = pathOf(request);
      if (path === `${API}/customers/${erpId}`) return json(200, { ...erpCustomer, branch, account: { userId: ownerId, branchCount, enabledBranchCount } });
      if (path === `/api/v1/security/users/${ownerId}`) return json(200, { ...ownerUser, status }, { ETag: `"v${version}"` });
      if (path === `/api/v1/security/users/${ownerId}/status`) {
        if (stale) {
          stale = false;
          version++;
          return json(412, { code: "precondition_failed", status: 412, title: "Cambió" });
        }
        status = (await request.clone().json()).status;
        version++;
        return json(204, null);
      }
      if (path === `${API}/customers/${erpId}/branch/disable`) {
        branch = { branchId: 7, disabled: true, disabledReason: (await request.clone().json()).reason };
        return json(204, null);
      }
      if (path === `${API}/customers/${erpId}/branch/enable`) {
        branch = { branchId: 7, disabled: false, disabledReason: null };
        return json(204, null);
      }
      return shared(request);
    };
  }

  const bodyOf = (calls: Request[], end: string) => calls.filter((request) => request.method === "POST" && pathOf(request).endsWith(end)).at(-1)!;

  it("el administrador suspende la cuenta con un motivo y después la reactiva", async () => {
    const calls = serve(customerWithAccount(), { me: admin });
    renderAt(`/panel/clientes/${erpId}`);

    const panel = await screen.findByRole("region", { name: "Cuenta en la plataforma" });
    expect(await within(panel).findByText("Activa")).toBeInTheDocument();
    expect(within(panel).getByRole("link", { name: "Ver en Usuarios" })).toHaveAttribute("href", `/panel/usuarios/${ownerId}`);
    await userEvent.click(within(panel).getByRole("button", { name: "Suspender cuenta" }));
    // HU-CUS-006 CA2: dice a cuántas sucursales afecta
    expect(within(panel).getByText(/afecta sus 3 sucursales/)).toBeInTheDocument();

    // Sin motivo no se envía
    await userEvent.click(within(panel).getByRole("button", { name: "Suspender cuenta" }));
    expect(within(panel).getByText("Escribe el motivo: queda en el historial.")).toBeInTheDocument();
    await userEvent.type(within(panel).getByLabelText("Motivo"), "Órdenes falsas");
    await userEvent.click(within(panel).getByRole("button", { name: "Suspender cuenta" }));

    expect(await within(panel).findByText("Suspendimos la cuenta.")).toBeInTheDocument();
    expect(bodyOf(calls, "/status").headers.get("If-Match")).toBe('"v1"');
    expect(await bodyOf(calls, "/status").json()).toEqual({ status: "suspended", reason: "Órdenes falsas" });

    await userEvent.click(await within(panel).findByRole("button", { name: "Reactivar cuenta" }));
    await userEvent.type(within(panel).getByLabelText("Motivo"), "Ya lo aclaramos");
    await userEvent.click(within(panel).getByRole("button", { name: "Reactivar cuenta" }));
    expect(await within(panel).findByText("Reactivamos la cuenta.")).toBeInTheDocument();
    expect(await bodyOf(calls, "/status").json()).toEqual({ status: "active", reason: "Ya lo aclaramos" });
  });

  it("si alguien cambió la cuenta mientras la veía, la recarga y lo explica", async () => {
    serve(customerWithAccount({ staleOnce: true }), { me: admin });
    renderAt(`/panel/clientes/${erpId}`);

    const panel = await screen.findByRole("region", { name: "Cuenta en la plataforma" });
    await userEvent.click(await within(panel).findByRole("button", { name: "Suspender cuenta" }));
    await userEvent.type(within(panel).getByLabelText("Motivo"), "Órdenes falsas");
    await userEvent.click(within(panel).getByRole("button", { name: "Suspender cuenta" }));
    expect(await within(panel).findByText(/Alguien cambió esta cuenta/)).toBeInTheDocument();
    expect(within(panel).getByLabelText("Motivo")).toHaveValue("Órdenes falsas");
  });

  it("el administrador deshabilita la sucursal y la vuelve a habilitar", async () => {
    const calls = serve(customerWithAccount(), { me: admin });
    renderAt(`/panel/clientes/${erpId}`);

    const panel = await screen.findByRole("region", { name: "Sucursal" });
    await userEvent.click(within(panel).getByRole("button", { name: "Deshabilitar sucursal" }));
    expect(within(panel).getByText(/Sus otras 2 sucursales y su cuenta siguen igual/)).toBeInTheDocument();
    expect(within(panel).getByLabelText(/Inactivar también en el ERP/)).toBeChecked();
    // El foco entra a la confirmación, y Escape la cierra y lo devuelve al botón
    expect(within(panel).getByLabelText("Motivo")).toHaveFocus();
    await userEvent.keyboard("{Escape}");
    expect(within(panel).queryByLabelText("Motivo")).not.toBeInTheDocument();
    expect(within(panel).getByRole("button", { name: "Deshabilitar sucursal" })).toHaveFocus();

    await userEvent.click(within(panel).getByRole("button", { name: "Deshabilitar sucursal" }));
    await userEvent.type(within(panel).getByLabelText("Motivo"), "La tienda cerró");
    await userEvent.click(within(panel).getByRole("button", { name: "Deshabilitar sucursal" }));
    expect(await within(panel).findByText("Deshabilitamos la sucursal. Al cliente le llega el aviso.")).toBeInTheDocument();
    expect(await bodyOf(calls, "/branch/disable").json()).toEqual({ reason: "La tienda cerró", syncErp: true });
    expect(await within(panel).findByText("Deshabilitada")).toBeInTheDocument();
    expect(within(panel).getByText("La tienda cerró")).toBeInTheDocument();

    await userEvent.click(within(panel).getByRole("button", { name: "Habilitar sucursal" }));
    await userEvent.type(within(panel).getByLabelText("Motivo"), "Volvió a abrir");
    await userEvent.click(within(panel).getByLabelText(/Activar también en el ERP/));
    await userEvent.click(within(panel).getByRole("button", { name: "Habilitar sucursal" }));
    expect(await within(panel).findByText("Habilitada")).toBeInTheDocument();
    expect(await bodyOf(calls, "/branch/enable").json()).toEqual({ reason: "Volvió a abrir", syncErp: false });
  });

  it("avisa si es la única sucursal habilitada", async () => {
    serve(customerWithAccount({ branchCount: 2, enabledBranchCount: 1 }), { me: admin });
    renderAt(`/panel/clientes/${erpId}`);
    await userEvent.click(await screen.findByRole("button", { name: "Deshabilitar sucursal" }));
    expect(screen.getByText(/Es su única sucursal habilitada: el cliente no tendrá desde dónde pedir/)).toBeInTheDocument();
  });

  it("sin cuenta lo dice, y el asesor solo ve el estado de la sucursal", async () => {
    serve((request) => (pathOf(request) === `${API}/customers/${erpId}` ? json(200, erpCustomer) : shared(request)), { me: admin });
    renderAt(`/panel/clientes/${erpId}`);
    expect(await screen.findByText("Este cliente no tiene cuenta en la plataforma.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /cuenta|sucursal/i })).not.toBeInTheDocument();
    cleanup();
    vi.unstubAllGlobals();

    const branch = { branchId: 7, disabled: true, disabledReason: "La tienda cerró" };
    serve((request) => (pathOf(request) === `${API}/customers/${erpId}` ? json(200, { ...erpCustomer, branch }) : shared(request)), { me: advisor });
    renderAt(`/panel/clientes/${erpId}`);
    expect(await screen.findByText("La tienda cerró")).toBeInTheDocument();
    expect(screen.queryByText("Cuenta en la plataforma")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /cuenta|sucursal/i })).not.toBeInTheDocument();
  });

  it("cartera no consulta los clientes", async () => {
    serve(shared, { me: billing });
    renderAt("/panel/clientes");
    expect(await screen.findByRole("heading", { name: "No tienes acceso a esta sección" })).toBeInTheDocument();
  });
});
