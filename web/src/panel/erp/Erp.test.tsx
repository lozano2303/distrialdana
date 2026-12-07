import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { admin, json, renderAt, serve } from "../../test/fakeServer";
import { todayInColombia } from "./queries";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const API = "/api/v1/erp/imports";
const pathOf = (request: Request) => new URL(request.url).pathname;

const importId = "0190a000-0000-7000-8000-0000000000i1";
const fileId = "0190a000-0000-7000-8000-0000000000f1";

const done = {
  importId,
  reportType: "customers_master",
  source: "file_upload",
  status: "completed_with_issues",
  fileName: "Maestra clientes.xlsx",
  cutoffDate: "2026-12-07",
  rowsRead: 3,
  rowsLoaded: 2,
  rowsWithErrors: 1,
  rowsWithWarnings: 1,
  failureReason: null,
  finishedAt: "2026-12-07T15:01:00Z",
  createdAt: "2026-12-07T15:00:00Z",
};

const page = (items: unknown[]) => ({ items, page: { number: 0, size: 20, totalElements: items.length, totalPages: 1 } });

const issues = page([
  { rowNumber: null, severity: "warning", field: null, detail: "3 clientes de la plataforma no vienen en el reporte: no se desactivaron." },
  { rowNumber: 4, severity: "error", field: "Código", detail: "La fila no tiene código de cliente." },
]);

afterEach(() => vi.unstubAllGlobals());

describe("Importaciones del ERP (HU-ERP-001)", () => {
  it("sube el maestro de clientes y muestra cómo quedó", async () => {
    const calls = serve(
      (request) => {
        const path = pathOf(request);
        if (path === "/api/v1/files/uploads" && request.method === "POST") {
          return json(201, { fileId, category: "erp_report", originalName: "Maestra clientes.xlsx", attached: false, createdAt: "2026-12-07T15:00:00Z" });
        }
        if (path === API && request.method === "POST") return json(202, { ...done, status: "received", rowsRead: 0, rowsLoaded: 0, rowsWithErrors: 0, rowsWithWarnings: 0, finishedAt: null }, { Location: `${API}/${importId}` });
        if (path === API) return json(200, page([done]));
        if (path === `${API}/${importId}`) return json(200, done);
        if (path === `${API}/${importId}/issues`) return json(200, issues);
        return undefined;
      },
      { me: admin },
    );
    renderAt("/panel/erp/importaciones");

    expect(await screen.findByRole("heading", { name: "Importaciones del ERP" })).toBeInTheDocument();
    expect(await screen.findByRole("link", { name: "Maestra clientes.xlsx" })).toBeInTheDocument();
    expect(screen.getByLabelText("Fecha de corte")).toHaveValue(todayInColombia());

    const file = new File(["contenido"], "Maestra clientes.xlsx", { type: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" });
    await userEvent.upload(screen.getByLabelText("Archivo (.xlsx)"), file);
    await userEvent.click(screen.getByRole("button", { name: "Subir e importar" }));

    expect(await screen.findByRole("heading", { name: "Maestra clientes.xlsx" })).toBeInTheDocument();
    const start = calls.find((request) => pathOf(request) === API && request.method === "POST");
    expect(await start?.json()).toEqual({ reportType: "customers_master", fileId, cutoffDate: todayInColombia() });
    const upload = calls.find((request) => pathOf(request) === "/api/v1/files/uploads");
    // Se lee como texto: el lector de multipart de Node no se lleva con el File de jsdom
    expect(await upload?.text()).toMatch(/name="category"\r\n\r\nerp_report/);

    expect(screen.getByText("Cargada con inconsistencias")).toBeInTheDocument();
    const table = await screen.findByRole("table");
    expect(within(table).getByText("Todo el archivo")).toBeInTheDocument();
    expect(within(table).getByText("La fila no tiene código de cliente.")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Errores" }));
    expect(calls.some((request) => pathOf(request).endsWith("/issues") && new URL(request.url).searchParams.get("severity") === "error")).toBe(true);
  });

  it("dice por qué se rechazó un reporte", async () => {
    serve(
      (request) =>
        pathOf(request) === `${API}/${importId}`
          ? json(200, { ...done, status: "rejected", rowsRead: 0, rowsLoaded: 0, rowsWithErrors: 0, rowsWithWarnings: 0, failureReason: "Faltan columnas: Agencia." })
          : undefined,
      { me: admin },
    );
    renderAt(`/panel/erp/importaciones/${importId}`);

    expect(await screen.findByText("No se cargó: el formato no se reconoce")).toBeInTheDocument();
    expect(screen.getByText(/Faltan columnas: Agencia\./)).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Inconsistencias" })).not.toBeInTheDocument();
  });

  it("solo entra el administrador", async () => {
    serve(() => undefined, { me: { ...admin, roles: ["sales_advisor"] } });
    renderAt("/panel/erp/importaciones");

    expect(await screen.findByRole("heading", { name: /no tienes acceso|sin permiso/i })).toBeInTheDocument();
  });
});
