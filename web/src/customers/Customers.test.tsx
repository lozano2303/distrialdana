import { screen, within } from "@testing-library/react";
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
      changedFields: erpCustomers.length ? ["address", "phone"] : [],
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

    expect(await screen.findByText((_, element) => element?.tagName === "LI" && /Calle 1 # 2-3, Centro — Neiva, Huila/.test(element.textContent ?? ""))).toBeInTheDocument();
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

    expect(await screen.findByText("Cambia: dirección, teléfono.")).toBeInTheDocument();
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
            ? [{ changeId: 41, customerId: erpId, erpCode: "C-00123", changeType: "data_update", changes: [{ field: "address", erpValue: "Carrera 9 # 9-9", newValue: "Calle 1 # 2-3" }], exportedAt: null, createdAt: "2026-12-05T15:00:00Z" }]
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
          return json(200, { ...erpCustomer, falseOrders: 2, deliveryRejections: 1, reservationsSuspended: true });
        }
        return shared(request);
      },
      { me: advisor },
    );
    renderAt(`/panel/clientes/${erpId}`);

    expect(await screen.findByRole("heading", { name: "Tienda Vieja" })).toBeInTheDocument();
    expect(screen.getByText(/Los datos vienen del ERP/)).toBeInTheDocument();
    expect(screen.getByText("Reservas suspendidas")).toBeInTheDocument();
    expect(screen.getByText("2")).toBeInTheDocument();
    // CA3: no hay cómo cambiarlo
    expect(screen.queryByRole("button", { name: /guardar|editar/i })).not.toBeInTheDocument();
  });

  it("cartera no consulta los clientes", async () => {
    serve(shared, { me: billing });
    renderAt("/panel/clientes");
    expect(await screen.findByRole("heading", { name: "No tienes acceso a esta sección" })).toBeInTheDocument();
  });
});
