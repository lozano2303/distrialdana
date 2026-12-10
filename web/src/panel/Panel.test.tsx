import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { admin, customer, json, renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const API = "/api/v1/security";
const pathOf = (request: Request) => new URL(request.url).pathname;

const laura = {
  userId: "0190a000-0000-7000-8000-000000000001",
  email: "laura@example.com",
  firstName: "Laura",
  lastName: "Gómez",
  userType: "internal",
  status: "active",
  roles: ["sales_advisor"],
  lastLoginAt: "2026-11-27T15:00:00Z",
  lockedUntil: null,
};

const roles = {
  items: [
    { code: "admin", name: "Administrador", description: "Gestiona usuarios", userType: "internal", permissions: [] },
    { code: "sales_advisor", name: "Asesor comercial", description: "Atiende cotizaciones", userType: "internal", permissions: [] },
    { code: "customer", name: "Cliente", description: "Cotiza", userType: "customer", permissions: [] },
  ],
};

const page = (items: unknown[]) => ({ items, page: { number: 0, size: 20, totalElements: items.length, totalPages: 1 } });

describe("Panel", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("un cliente que entra a /panel ve que no tiene acceso", async () => {
    serve(undefined, { me: customer });
    renderAt("/panel");

    expect(await screen.findByRole("heading", { name: "No tienes acceso a esta sección" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Panel" })).not.toBeInTheDocument();
  });

  it("un asesor entra al panel, pero no a usuarios", async () => {
    serve(undefined, { me: { ...admin, roles: ["sales_advisor"] } });
    renderAt("/panel/usuarios");

    expect(await screen.findByRole("heading", { name: "No tienes acceso a esta sección" })).toBeInTheDocument();
    const menu = screen.getByRole("navigation", { name: "Secciones del panel" });
    expect(menu).not.toHaveTextContent("Usuarios");
  });

  it("el administrador ve sus secciones en el menú y en el inicio", async () => {
    serve(undefined, { me: admin });
    renderAt("/panel");

    expect(await screen.findByRole("heading", { name: "Panel" })).toBeInTheDocument();
    const menu = screen.getByRole("navigation", { name: "Secciones del panel" });
    expect(menu).toHaveTextContent("Usuarios");
    expect(menu).toHaveTextContent("Auditoría");
  });

  it("los filtros de usuarios van en la URL y en la consulta", async () => {
    const calls = serve(
      (request) => {
        if (pathOf(request) === `${API}/roles`) return json(200, roles);
        if (pathOf(request) === `${API}/users`) return json(200, page([laura]));
      },
      { me: admin },
    );
    const router = renderAt("/panel/usuarios");

    expect(await screen.findByRole("link", { name: "Laura Gómez" })).toBeInTheDocument();
    await userEvent.selectOptions(screen.getByLabelText("Estado"), "locked");

    await vi.waitFor(() => expect(router.state.location.search).toBe("?estado=locked"));
    await vi.waitFor(() =>
      expect(calls.some((request) => pathOf(request) === `${API}/users` && new URL(request.url).searchParams.get("status") === "locked")).toBe(true),
    );
  });

  it("guarda los roles con la versión que leyó y explica last_admin", async () => {
    const calls = serve(
      (request) => {
        if (pathOf(request) === `${API}/roles`) return json(200, roles);
        if (pathOf(request) === `${API}/users/${laura.userId}` && request.method === "GET") return json(200, laura, { ETag: '"u1"' });
        if (pathOf(request) === `${API}/users/${laura.userId}/roles`) {
          return json(422, { code: "last_admin", status: 422, title: "Es el último administrador", detail: "Asigna admin a otra cuenta antes de quitárselo." });
        }
      },
      { me: admin },
    );
    renderAt(`/panel/usuarios/${laura.userId}`);

    await userEvent.click(await screen.findByRole("checkbox", { name: /Administrador/ }));
    await userEvent.click(screen.getByRole("button", { name: "Guardar los roles" }));

    expect(await screen.findByText("Asigna admin a otra cuenta antes de quitárselo.")).toBeInTheDocument();
    const put = calls.find((request) => request.method === "PUT");
    expect(put?.headers.get("If-Match")).toBe('"u1"');
    expect(await put?.json()).toEqual({ roles: ["sales_advisor", "admin"] });
  });

  it("cambiar el estado pide el motivo y avisa que se cierran las sesiones", async () => {
    const calls = serve(
      (request) => {
        if (pathOf(request) === `${API}/roles`) return json(200, roles);
        if (pathOf(request) === `${API}/users/${laura.userId}` && request.method === "GET") return json(200, laura, { ETag: '"u1"' });
        if (pathOf(request).endsWith("/status")) return json(204, null, { ETag: '"u2"' });
      },
      { me: admin },
    );
    renderAt(`/panel/usuarios/${laura.userId}`);

    // El estado se cambia desde la tarjeta de la cuenta, junto al estado actual
    const card = (await screen.findByRole("heading", { name: "Cuenta" })).closest("section")!;
    expect(screen.queryByLabelText("Pasar a")).not.toBeInTheDocument();
    await userEvent.click(within(card).getByRole("button", { name: "Cambiar estado" }));
    await userEvent.selectOptions(within(card).getByLabelText("Pasar a"), "suspended");
    expect(screen.getByText("Al suspenderla se cierran todas sus sesiones.")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Cambiar el estado" }));
    expect(await screen.findByText("Escribe el motivo: queda en el historial.")).toBeInTheDocument();

    await userEvent.type(screen.getByLabelText("Motivo"), "Salió de la empresa");
    await userEvent.click(screen.getByRole("button", { name: "Cambiar el estado" }));

    expect(await screen.findByText("La cuenta quedó suspendida.")).toBeInTheDocument();
    const post = calls.find((request) => pathOf(request).endsWith("/status"));
    expect(post?.headers.get("If-Match")).toBe('"u1"');
    expect(await post?.json()).toEqual({ status: "suspended", reason: "Salió de la empresa" });
  });

  it("una cuenta bloqueada por intentos dice hasta cuándo y se puede desbloquear", async () => {
    const soon = new Date(Date.now() + 10 * 60_000).toISOString();
    const lapsed = { ...laura, userId: "0190a000-0000-7000-8000-000000000002", email: "pedro@example.com", firstName: "Pedro", lockedUntil: "2026-01-01T15:00:00Z" };
    const calls = serve(
      (request) => {
        if (pathOf(request) === `${API}/roles`) return json(200, roles);
        if (pathOf(request) === `${API}/users`) return json(200, page([{ ...laura, lockedUntil: soon }, lapsed]));
        if (pathOf(request) === `${API}/users/${laura.userId}`) return json(200, { ...laura, lockedUntil: soon }, { ETag: '"u1"' });
        if (pathOf(request).endsWith("/unlock")) return json(204, null);
      },
      { me: admin },
    );
    renderAt("/panel/usuarios");

    // HU-SEC-005 CA4: la etiqueta va junto al estado, que sigue Activa; un bloqueo vencido no se muestra
    const row = (await screen.findByRole("link", { name: "Laura Gómez" })).closest("tr")!;
    expect(within(row).getByText(/^Bloqueada hasta las /)).toBeInTheDocument();
    const other = screen.getByRole("link", { name: "Pedro Gómez" }).closest("tr")!;
    expect(within(other).queryByText(/Bloqueada/)).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("link", { name: "Laura Gómez" }));
    const card = (await screen.findByRole("heading", { name: "Cuenta" })).closest("section")!;
    expect(within(card).getByText(/^Bloqueada hasta las /)).toBeInTheDocument();
    await userEvent.click(within(card).getByRole("button", { name: "Desbloquear la cuenta" }));

    expect(await screen.findByText("Desbloqueamos la cuenta. Ya puede volver a ingresar.")).toBeInTheDocument();
    expect(calls.some((request) => pathOf(request).endsWith("/unlock"))).toBe(true);
  });

  it("no deja cambiar el estado de la propia cuenta", async () => {
    serve(
      (request) => {
        if (pathOf(request) === `${API}/roles`) return json(200, roles);
        if (pathOf(request) === `${API}/users/${admin.userId}`) return json(200, { ...laura, userId: admin.userId, roles: ["admin"] }, { ETag: '"u1"' });
      },
      { me: admin },
    );
    renderAt(`/panel/usuarios/${admin.userId}`);

    expect(await screen.findByText(/No puedes cambiar el estado de tu propia cuenta/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Cambiar estado" })).not.toBeInTheDocument();
    expect(screen.queryByLabelText("Pasar a")).not.toBeInTheDocument();
  });

  it("la auditoría pone nombre a quien hizo el cambio y trae más con el cursor", async () => {
    const entry = (n: number) => ({
      userId: laura.userId,
      module: "security",
      action: "user_role.update",
      entityName: "app_user",
      entityId: `0190a000-0000-7000-8000-00000000010${n}`,
      oldValues: { roles: [] },
      newValues: { roles: ["sales_advisor"] },
      createdAt: `2026-11-2${n}T10:00:00Z`,
    });
    const calls = serve(
      (request) => {
        const url = new URL(request.url);
        if (url.pathname === `${API}/audit-log`) {
          return url.searchParams.get("after") === "c2" ? json(200, { items: [entry(1)], nextCursor: null }) : json(200, { items: [entry(2)], nextCursor: "c2" });
        }
        if (url.pathname === `${API}/users/${laura.userId}`) return json(200, laura, { ETag: '"u1"' });
      },
      { me: admin },
    );
    renderAt("/panel/auditoria?modulo=security");

    expect((await screen.findAllByRole("link", { name: "Laura Gómez" })).length).toBe(1);
    await userEvent.click(screen.getByRole("button", { name: "Ver más" }));

    await vi.waitFor(() => expect(screen.getAllByRole("link", { name: "Laura Gómez" })).toHaveLength(2));
    expect(screen.queryByRole("button", { name: "Ver más" })).not.toBeInTheDocument();
    const audits = calls.filter((request) => pathOf(request) === `${API}/audit-log`);
    expect(new URL(audits[0].url).searchParams.get("module")).toBe("security");
    // El autor se pide una sola vez aunque aparezca en varias entradas
    expect(calls.filter((request) => pathOf(request) === `${API}/users/${laura.userId}`)).toHaveLength(1);
  });

  it("la auditoría filtra por quien hizo el cambio, por lo que cambió y por fechas, sin pegar ids", async () => {
    const product = { productId: "0190a000-0000-7000-8000-0000000000p1", slug: "arroz", name: "Arroz Diana 500 g" };
    const calls = serve(
      (request) => {
        const url = new URL(request.url);
        if (url.pathname === `${API}/audit-log`) return json(200, { items: [], nextCursor: null });
        if (url.pathname === `${API}/users` && url.searchParams.get("q") === "lau") {
          return json(200, page([laura, { ...laura, userId: "0190a000-0000-7000-8000-000000000009", email: "laura.cliente@example.com", userType: "customer" }]));
        }
        if (url.pathname === `${API}/users/${laura.userId}`) return json(200, laura, { ETag: '"u1"' });
        if (url.pathname === "/api/v1/catalog/products" && url.searchParams.get("q") === "arroz") return json(200, page([product]));
        if (url.pathname === `/api/v1/catalog/products/${product.productId}`) return json(200, product);
      },
      { me: admin },
    );
    const router = renderAt("/panel/auditoria");
    const lastAudit = () => new URL(calls.filter((request) => pathOf(request) === `${API}/audit-log`).at(-1)!.url).searchParams;

    // Quién: solo las cuentas internas
    await userEvent.type(await screen.findByLabelText("Quién hizo el cambio"), "lau");
    const people = await screen.findByRole("list", { name: "Resultados para quién hizo el cambio" });
    expect(within(people).getAllByRole("button")).toHaveLength(1);
    await userEvent.click(within(people).getByRole("button", { name: /Laura Gómez/ }));
    expect(await screen.findByText("Cambios de Laura Gómez")).toBeInTheDocument();
    await vi.waitFor(() => expect(lastAudit().get("userId")).toBe(laura.userId));

    // Lo que cambió: un producto por su nombre
    await userEvent.selectOptions(screen.getByLabelText("Qué cambió"), "product");
    await userEvent.type(await screen.findByLabelText("Buscar el producto"), "arroz");
    await userEvent.click(await screen.findByRole("button", { name: "Arroz Diana 500 g" }));
    expect(await screen.findByText("Cambios a Arroz Diana 500 g")).toBeInTheDocument();
    await vi.waitFor(() => expect(lastAudit().get("entityId")).toBe(product.productId));

    // Fechas
    await userEvent.type(screen.getByLabelText("Desde"), "2026-12-01");
    await userEvent.type(screen.getByLabelText("Hasta"), "2026-12-10");
    await userEvent.click(screen.getByRole("button", { name: "Filtrar por fechas" }));
    await vi.waitFor(() => expect(lastAudit().get("from")).toBe("2026-12-01"));
    expect(lastAudit().get("to")).toBe("2026-12-10");
    expect(router.state.location.search).toContain("desde=2026-12-01");
  });
});
