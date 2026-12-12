import { act, cleanup, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { admin, json, renderAt, serve } from "../../test/fakeServer";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const API = "/api/v1/customers";
const pathOf = (request: Request) => new URL(request.url).pathname;

const coverage = {
  items: [
    { agencyId: 1, name: "Agencia Centro", municipalityName: "Neiva", departmentName: "Huila", isHeadquarters: true, municipalities: [{ municipalityId: 1, name: "Neiva", departmentName: "Huila" }] },
    { agencyId: 2, name: "Agencia Sur", municipalityName: "Pitalito", departmentName: "Huila", isHeadquarters: false, municipalities: [{ municipalityId: 2, name: "Pitalito", departmentName: "Huila" }] },
  ],
};

const changeId = "0190a000-0000-7000-8000-0000000000c1";
const registrationId = "0190a000-0000-7000-8000-0000000000f1";
const customerId = "0190a000-0000-7000-8000-0000000000e1";
const otherCustomerId = "0190a000-0000-7000-8000-0000000000e2";

const branch = { address: "Calle 1 # 2-3", neighborhood: "Centro", municipalityId: 1, latitude: 2.9273, longitude: -75.2819 };

const summary = (more = {}) => ({
  changeId,
  registrationId,
  changeType: "branch_update",
  status: "pending",
  businessName: "Tienda de Ejemplo",
  agencyIds: [1],
  createdAt: "2026-12-12T15:00:00Z",
  ...more,
});

const branchUpdate = (more = {}) => ({
  ...summary(),
  version: 0,
  branchId: 7,
  customerId,
  currentBranch: branch,
  branch: { ...branch, address: "Calle 4 # 5-6" },
  changedFields: ["address"],
  erpSyncRequired: false,
  agencyChanges: false,
  ...more,
});

const mainInfo = {
  ...summary({ changeType: "main_info" }),
  version: 0,
  currentMainInfo: { legalName: "Comercializadora de Ejemplo", businessName: "Tienda de Ejemplo" },
  mainInfo: { legalName: "Comercializadora de Ejemplo", businessName: "Tienda Nueva" },
  changedFields: ["businessName"],
  erpSyncRequired: false,
  agencyChanges: false,
};

const erpCustomer = (id: string, erpCode: string, address: string) => ({
  customerId: id,
  erpCode,
  businessName: "TIENDA DE EJEMPLO",
  taxId: "900111222-3",
  agencyId: 1,
  municipalityId: 1,
  address,
  latitude: null,
  longitude: null,
  active: true,
  deliveryRejections: 0,
  falseOrders: 0,
  reservationsSuspended: false,
});

const newBranch = (erpCustomers: unknown[] = [erpCustomer(customerId, "C-1", "Calle 10 # 1-1"), erpCustomer(otherCustomerId, "C-2", "Calle 99")]) => ({
  ...summary({ changeType: "new_branch" }),
  version: 0,
  branch: { ...branch, address: "Calle 10 # 1-1" },
  changedFields: [],
  erpSyncRequired: false,
  agencyChanges: false,
  erpCustomers,
  suggestedCustomerId: erpCustomers.length ? customerId : null,
});

const advisor = { ...admin, roles: ["sales_advisor"] };
const billing = { ...admin, roles: ["billing"] };
const noContent = () => json(204, null);

/** Responde el cambio con su versión; al actuar sobre él queda en {@code next}. */
function changeServer(review: Record<string, unknown>, me = advisor, next: Record<string, unknown> = {}, act?: () => Response) {
  let current = review;
  return serve(
    (request) => {
      const path = pathOf(request);
      if (path === "/api/v1/locations/coverage") return json(200, coverage);
      if (path === `${API}/business-changes/${changeId}`) return json(200, current, { ETag: `"${String(current.version)}"` });
      if (path.startsWith(`${API}/business-changes/${changeId}/`)) {
        current = { ...current, version: Number(current.version) + 1, ...next };
        return act?.() ?? noContent();
      }
    },
    { me },
  );
}

const open = () => renderAt(`/panel/clientes/registros/cambios/${changeId}`);
const sent = async (calls: Request[], action: string) => {
  const call = calls.find((request) => pathOf(request).endsWith(`/${action}`));
  const text = await call?.text();
  return { ifMatch: call?.headers.get("If-Match"), body: text ? (JSON.parse(text) as unknown) : undefined };
};

describe("Revisión de los cambios del negocio (HU-CUS-005)", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("la pestaña Cambios lista lo que está por revisar", async () => {
    const calls = serve(
      (request) => {
        const path = pathOf(request);
        if (path === "/api/v1/locations/coverage") return json(200, coverage);
        if (path === `${API}/business-registrations`) return json(200, { items: [], page: { number: 0, size: 20, totalElements: 0, totalPages: 0 } });
        if (path === `${API}/business-changes`) {
          return json(200, {
            items: [summary(), summary({ changeId: "c2", changeType: "new_branch", status: "new_customer", agencyIds: [] })],
            page: { number: 0, size: 20, totalElements: 2, totalPages: 1 },
          });
        }
      },
      { me: advisor },
    );
    renderAt("/panel/clientes/registros");
    const tabs = await screen.findByRole("navigation", { name: "Registros y cambios" });
    expect(within(tabs).getByRole("link", { name: "Registros" })).toHaveAttribute("aria-current", "page");
    await userEvent.click(within(tabs).getByRole("link", { name: "Cambios" }));

    const rows = within(await screen.findByRole("table")).getAllByRole("row");
    expect(rows[1]).toHaveTextContent(/Tienda de Ejemplo.*Datos de una sucursal.*En revisión.*Agencia Centro/);
    expect(rows[2]).toHaveTextContent(/Sucursal nueva.*En cartera.*Sin agencia/);
    expect(within(rows[1]).getByRole("link")).toHaveAttribute("href", `/panel/clientes/registros/cambios/${changeId}`);
    expect(screen.getByRole("link", { name: "Registros" })).not.toHaveAttribute("aria-current");

    await userEvent.selectOptions(screen.getByLabelText("Estado"), "rejected");
    await vi.waitFor(() => expect(calls.some((request) => new URL(request.url).searchParams.get("status") === "rejected")).toBe(true));
  });

  it("muestra solo lo que cambia y lo aprueba también para el ERP", async () => {
    const calls = changeServer(branchUpdate(), advisor, { status: "approved", changedFields: [] });
    open();
    const table = await screen.findByRole("table");
    expect(within(table).getAllByRole("row")).toHaveLength(2);
    expect(within(table).getAllByRole("row")[1]).toHaveTextContent(/Dirección.*Calle 1 # 2-3.*Calle 4 # 5-6/);
    expect(screen.getByRole("link", { name: "Ver cliente" })).toHaveAttribute("href", `/panel/clientes/${customerId}`);
    expect(screen.getByRole("checkbox", { name: /Actualizar también en el ERP/ })).toBeChecked();
    await userEvent.click(screen.getByRole("button", { name: "Aprobar" }));

    expect(await screen.findByText("Aprobado. El cambio quedó en la lista para el ERP y al cliente le llegó el aviso.")).toBeInTheDocument();
    expect(await sent(calls, "approve")).toEqual({ ifMatch: '"0"', body: { syncErp: true } });
    expect(screen.queryByRole("button", { name: "Aprobar" })).not.toBeInTheDocument();
  });

  it("puede dejar el nombre solo en la plataforma", async () => {
    const calls = changeServer(mainInfo, advisor, { status: "approved" });
    open();
    expect(await screen.findByText("Tienda Nueva")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("checkbox", { name: /Actualizar también en el ERP/ }));
    expect(screen.getByText(/queda solo en la plataforma/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Aprobar" }));
    expect(await screen.findByText("Aprobado solo en la plataforma. Al cliente le llegó el aviso.")).toBeInTheDocument();
    expect((await sent(calls, "approve")).body).toEqual({ syncErp: false });
  });

  it("otro municipio va siempre al ERP y avisa si cambia la agencia", async () => {
    changeServer(
      branchUpdate({ branch: { ...branch, municipalityId: 2 }, changedFields: ["municipalityId"], erpSyncRequired: true, agencyChanges: true }),
    );
    open();
    const box = await screen.findByRole("checkbox", { name: /Actualizar también en el ERP/ });
    expect(box).toBeChecked();
    expect(box).toBeDisabled();
    expect(await screen.findByText("Pitalito, Huila")).toBeInTheDocument();
    expect(screen.getByText(/El municipio nuevo es de otra agencia/)).toBeInTheDocument();
  });

  it("une la sucursal nueva al cliente del ERP ya escogido", async () => {
    const calls = changeServer(newBranch(), advisor, { status: "approved" });
    open();
    expect(await screen.findByLabelText("Cliente del ERP")).toHaveValue(customerId);
    expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
    await userEvent.selectOptions(screen.getByLabelText("Cliente del ERP"), otherCustomerId);
    await userEvent.click(screen.getByRole("button", { name: "Aprobar" }));
    expect(await screen.findByText("Aprobada. Al cliente le llegó el aviso y ya puede pedir desde esa sucursal.")).toBeInTheDocument();
    expect((await sent(calls, "approve")).body).toEqual({ customerId: otherCustomerId });
  });

  it("si la sucursal no está en el ERP, pasa a cartera y cartera la aprueba con el código", async () => {
    const calls = changeServer(newBranch([]), advisor, { status: "new_customer" });
    open();
    expect(await screen.findByText(/No hay clientes del ERP sin cuenta con este documento/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Aprobar" })).toBeDisabled();
    await userEvent.click(screen.getByRole("button", { name: "Pasar a cartera" }));
    expect(await screen.findByText("La pasamos a cartera para crearla en el ERP.")).toBeInTheDocument();
    expect(await sent(calls, "send-to-credit")).toEqual({ ifMatch: '"0"', body: undefined });
    expect(screen.queryByRole("button", { name: "Aprobar" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Rechazar" })).not.toBeInTheDocument();
    vi.unstubAllGlobals();
    cleanup();

    const later = changeServer({ ...newBranch([]), status: "new_customer", version: 1 }, billing, { status: "approved" });
    open();
    await userEvent.type(await screen.findByLabelText("Código del ERP"), " N-777 ");
    // Cartera no consulta la ficha de los clientes
    expect(screen.queryByRole("link", { name: "Ver cliente" })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Aprobar" }));
    expect(await screen.findByText(/Aprobada\. Al cliente le llegó el aviso/)).toBeInTheDocument();
    expect(await sent(later, "approve")).toEqual({ ifMatch: '"1"', body: { erpCode: "N-777" } });
  });

  it("rechazar pide el motivo", async () => {
    const calls = changeServer(branchUpdate(), advisor, { status: "rejected" });
    open();
    await userEvent.click(await screen.findByRole("button", { name: "Rechazar" }));
    const confirm = screen.getByRole("button", { name: "Rechazar con este motivo" });
    expect(confirm).toBeDisabled();
    await userEvent.type(screen.getByLabelText("Motivo"), "Esa dirección no existe");
    await userEvent.click(confirm);
    expect(await screen.findByText("Rechazado. Al cliente le llegó el motivo.")).toBeInTheDocument();
    expect((await sent(calls, "reject")).body).toEqual({ note: "Esa dirección no existe" });
  });

  it("si el cliente lo canceló mientras lo veía, lo recarga y lo explica", async () => {
    changeServer(branchUpdate(), advisor, { status: "cancelled" }, () =>
      json(412, { code: "precondition_failed", status: 412, title: "Alguien cambió esto" }),
    );
    open();
    await userEvent.click(await screen.findByRole("button", { name: "Aprobar" }));
    expect(await screen.findByText("Este cambio se movió mientras lo veías. Ya lo recargué: míralo otra vez.")).toBeInTheDocument();
    expect(screen.getByText("Cancelado")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Aprobar" })).not.toBeInTheDocument();
  });

  it("al pasar a otro cambio no conserva lo que se escogió en el anterior", async () => {
    serve(
      (request) => {
        const path = pathOf(request);
        if (path === "/api/v1/locations/coverage") return json(200, coverage);
        if (path === `${API}/business-changes/${changeId}`) return json(200, mainInfo, { ETag: '"0"' });
        if (path === `${API}/business-changes/c2`) return json(200, branchUpdate({ changeId: "c2" }), { ETag: '"0"' });
      },
      { me: advisor },
    );
    const router = open();
    await screen.findByText("Tienda Nueva");
    await act(() => router.navigate("/panel/clientes/registros/cambios/c2"));
    await screen.findByText("Calle 4 # 5-6");
    await userEvent.click(screen.getByRole("checkbox", { name: /Actualizar también en el ERP/ }));
    // Ya está cargado: pasa directo, sin el "Cargando…" que desmonta la revisión
    await act(() => router.navigate(`/panel/clientes/registros/cambios/${changeId}`));
    expect(await screen.findByText("Tienda Nueva")).toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: /Actualizar también en el ERP/ })).toBeChecked();
  });

  it("el registro aprobado enlaza a sus cambios abiertos", async () => {
    serve(
      (request) => {
        const path = pathOf(request);
        if (path === "/api/v1/locations/coverage") return json(200, coverage);
        if (path === `${API}/business-changes`) {
          return json(200, {
            items: [summary(), summary({ changeId: "c2", registrationId: "otro", changeType: "main_info" })],
            page: { number: 0, size: 100, totalElements: 2, totalPages: 1 },
          });
        }
        if (path === `${API}/business-registrations/${registrationId}`) {
          return json(
            200,
            {
              registrationId,
              status: "approved",
              version: 1,
              documentType: "NIT",
              taxId: "900111222-3",
              legalName: "Comercializadora de Ejemplo",
              businessName: "Tienda de Ejemplo",
              phone: "3000000000",
              email: "tienda@example.com",
              branches: [],
              branchReviews: [],
              quickReviewRequested: false,
              documentHasApprovedAccount: false,
              createdAt: "2026-12-05T15:00:00Z",
            },
            { ETag: '"1"' },
          );
        }
      },
      { me: advisor },
    );
    renderAt(`/panel/clientes/registros/${registrationId}`);
    const section = await screen.findByRole("region", { name: "Cambios por revisar" });
    const links = within(section).getAllByRole("link");
    expect(links).toHaveLength(1);
    expect(links[0]).toHaveTextContent("Datos de una sucursal");
    expect(links[0]).toHaveAttribute("href", `/panel/clientes/registros/cambios/${changeId}`);
  });
});
