import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { formatDate, formatDay } from "../../account/queries";
import { admin, advisor, json, renderAt, serve } from "../../test/fakeServer";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

// HU-CUS-003 en el panel: los casos del negocio y levantar la suspensión (12-ux-ui/reservation-suspension.md, S3 y S4)

const CUSTOMER_ID = "0190a000-0000-7000-8000-0000000000e1";
const OTHER_BRANCH = "0190a000-0000-7000-8000-0000000000e2";
const OWNER = "0190a000-0000-7000-8000-0000000000c1";
const PATH = `/api/v1/customers/customers/${CUSTOMER_ID}`;
const REASON = "3 cancelaciones por posible orden falsa en 90 días";
const LIFT = { name: "Levantar suspensión" };

const incident = (id: number, overrides = {}) => ({
  incidentId: id,
  incidentType: "false_order",
  customerId: CUSTOMER_ID,
  address: "Calle 1 # 2-3",
  sourceId: `0190a000-0000-7000-8000-00000000010${id}`,
  reason: "Pidió 40 cajas y no contesta",
  createdByName: "Ana Ficticia",
  createdAt: "2027-01-02T13:02:00Z",
  ...overrides,
});

const active = {
  suspensionId: 2,
  reason: REASON,
  suspendedBySystem: true,
  liftedAt: null,
  liftedByName: null,
  liftNote: null,
  createdAt: "2027-01-02T13:02:00Z",
};
const lifted = {
  ...active,
  suspensionId: 1,
  liftedAt: "2026-10-12T15:00:00Z",
  liftedByName: "Marta Ficticia",
  liftNote: "Hablé con el dueño: fue un empleado",
  createdAt: "2026-10-10T15:00:00Z",
};

interface Options {
  me?: typeof admin;
  suspended?: boolean;
  incidents?: ReturnType<typeof incident>[];
  history?: unknown[];
  account?: unknown;
  lift?: () => Response;
}

/** La ficha de un cliente en el servidor falso. Los casos van de a 2 por página. */
function open({
  me = admin,
  suspended = true,
  incidents = [incident(1)],
  history,
  account = { userId: OWNER, branchCount: 3, enabledBranchCount: 3 },
  lift,
}: Options = {}) {
  let isSuspended = suspended;
  let items = history ?? (suspended ? [active] : []);
  const calls = serve(
    async (request) => {
      const url = new URL(request.url);
      if (url.pathname === PATH) {
        return json(200, {
          customerId: CUSTOMER_ID,
          erpCode: "C-00123",
          businessName: "Tienda de Ejemplo",
          agencyId: 1,
          active: true,
          deliveryRejections: 0,
          falseOrders: 3,
          reservationsSuspended: isSuspended,
          ...(account && me === admin ? { account } : {}),
        });
      }
      if (url.pathname === `${PATH}/incidents`) {
        const from = Number(url.searchParams.get("after") ?? 0);
        return json(200, { items: incidents.slice(from, from + 2), nextCursor: from + 2 < incidents.length ? String(from + 2) : null });
      }
      if (url.pathname === `${PATH}/reservation-suspensions`) return json(200, { items });
      if (url.pathname === `${PATH}/reservation-suspensions/lift`) {
        isSuspended = false;
        items = [lifted];
        return lift?.() ?? json(204, null);
      }
      if (url.pathname === "/api/v1/locations/coverage") return json(200, { items: [] });
    },
    { me },
  );
  renderAt(`/panel/clientes/${CUSTOMER_ID}`);
  return calls;
}

const section = async () => within(await screen.findByRole("region", { name: "Incidencias" }));
const requests = (calls: Request[], end: string) => calls.filter((request) => new URL(request.url).pathname.endsWith(end));

/** Abre el diálogo para levantarla. */
async function lifting(options?: Options) {
  const calls = open(options);
  await userEvent.click(await (await section()).findByRole("button", LIFT));
  return { calls, dialog: within(await screen.findByRole("dialog", { name: "¿Levantar la suspensión de Tienda de Ejemplo?" })) };
}

afterEach(() => vi.unstubAllGlobals());

describe("Los casos (S3)", () => {
  it("muestra cada uno con su sucursal, quién lo marcó, la nota y su cotización", async () => {
    open({
      suspended: false,
      incidents: [incident(1), incident(2, { customerId: OTHER_BRANCH, address: "Carrera 5 # 6-7", reason: null, createdByName: null })],
    });
    const incidents = await section();

    const [first, second] = await incidents.findAllByRole("listitem");
    expect(first).toHaveTextContent(`Posible orden falsa · ${formatDate("2027-01-02T13:02:00Z")}`);
    expect(first).toHaveTextContent("Calle 1 # 2-3 · La marcó Ana Ficticia");
    expect(first).toHaveTextContent("Pidió 40 cajas y no contesta");
    expect(within(first).getByRole("link", { name: /^Ver cotización/ })).toHaveAttribute("href", `/panel/cotizaciones/${incident(1).sourceId}`);
    expect(second).toHaveTextContent("Carrera 5 # 6-7");
    expect(second).not.toHaveTextContent("La marcó");
    expect(second).toHaveTextContent("Sin nota");
    expect(incidents.queryByRole("button", LIFT)).toBeNull();
  });

  it("un pedido que no recibió no enlaza a una cotización", async () => {
    open({ suspended: false, incidents: [incident(1, { incidentType: "delivery_rejection" })] });

    const item = await (await section()).findByRole("listitem");
    expect(item).toHaveTextContent("Pedido que no recibió");
    expect(within(item).queryByRole("link")).toBeNull();
  });

  it("sin incidencias lo dice", async () => {
    open({ suspended: false, incidents: [] });
    expect(await (await section()).findByText("Sin incidencias.")).toBeInTheDocument();
  });

  it("las demás salen con Ver más", async () => {
    open({ suspended: false, incidents: [incident(1), incident(2), incident(3, { address: "Calle 9 # 9-9" })] });
    const incidents = await section();
    await incidents.findAllByRole("listitem");
    expect(incidents.queryByText(/Calle 9 # 9-9/)).toBeNull();

    await userEvent.click(incidents.getByRole("button", { name: "Ver más" }));

    expect(await incidents.findByText(/Calle 9 # 9-9/)).toBeInTheDocument();
    expect(incidents.queryByRole("button", { name: "Ver más" })).toBeNull();
  });

  it("suspendido, el administrador ve desde cuándo, por qué, a cuántas sucursales afecta y las anteriores", async () => {
    open({ history: [active, lifted] });
    const incidents = await section();

    expect(await incidents.findByText(`Reservas suspendidas desde el ${formatDate(active.createdAt)}`)).toBeInTheDocument();
    expect(incidents.getByText(`${REASON}.`)).toBeInTheDocument();
    expect(incidents.getByText("Afecta las 3 sucursales del negocio.")).toBeInTheDocument();
    expect(incidents.getByRole("heading", { name: "Suspensiones anteriores" })).toBeInTheDocument();
    expect(incidents.getByText(`${formatDay(lifted.createdAt)} a ${formatDay(lifted.liftedAt)} · La levantó Marta Ficticia`)).toBeInTheDocument();
    expect(incidents.getByText(/Hablé con el dueño: fue un empleado/)).toBeInTheDocument();
  });

  it("el asesor ve los casos y que está suspendido, sin el botón ni las anteriores", async () => {
    const calls = open({ me: advisor });
    const incidents = await section();

    expect(await incidents.findByText(/Pidió 40 cajas/)).toBeInTheDocument();
    expect(incidents.getByText("No puede apartar cajas desde ninguna sucursal hasta que un administrador revise el caso.")).toBeInTheDocument();
    expect(incidents.queryByRole("button", LIFT)).toBeNull();
    expect(requests(calls, "/reservation-suspensions")).toHaveLength(0);
  });
});

describe("Levantar la suspensión (S4)", () => {
  it("empieza en Volver, pide la nota y al levantarla lo anuncia", async () => {
    const { calls, dialog } = await lifting();
    expect(dialog.getByRole("button", { name: "Volver" })).toHaveFocus();
    expect(
      dialog.getByText(/Podrá volver a pedir desde sus 3 sucursales y la cuenta de órdenes falsas empieza de cero\. Le avisamos al cliente\./),
    ).toBeInTheDocument();

    await userEvent.type(dialog.getByLabelText("¿Qué revisaste? (obligatorio)"), "  Hablé con el dueño ");
    await userEvent.click(dialog.getByRole("button", LIFT));

    const done = await screen.findByText("Levantamos la suspensión.");
    expect(done.closest("[role=status]")).not.toBeNull();
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(screen.getByRole("heading", { name: "Incidencias" })).toHaveFocus();
    expect(await requests(calls, "/lift")[0].json()).toEqual({ note: "Hablé con el dueño" });
    await waitFor(() => expect(screen.queryByText(/^Reservas suspendidas/)).toBeNull());
    expect(await screen.findByText(/La levantó Marta Ficticia/)).toBeInTheDocument();
  });

  it("sin la nota no la levanta: lo dice en el campo, con el foco ahí", async () => {
    const { calls, dialog } = await lifting();
    await userEvent.type(dialog.getByLabelText("¿Qué revisaste? (obligatorio)"), "   ");
    await userEvent.click(dialog.getByRole("button", LIFT));

    const note = dialog.getByLabelText("¿Qué revisaste? (obligatorio)");
    expect(note).toHaveFocus();
    expect(note).toBeInvalid();
    expect(note).toHaveAccessibleDescription(/Escribe qué revisaste\./);
    expect(dialog.getByRole("alert")).toHaveTextContent("Escribe qué revisaste.");
    expect(requests(calls, "/lift")).toHaveLength(0);

    await userEvent.type(note, "x");
    expect(note).not.toBeInvalid();
  });

  it("si otro administrador ya la levantó, lo dice y actualiza la ficha", async () => {
    const { dialog } = await lifting({
      lift: () => json(409, { code: "reservations_not_suspended", status: 409, title: "Las reservas no están suspendidas" }),
    });
    await userEvent.type(dialog.getByLabelText("¿Qué revisaste? (obligatorio)"), "Hablé con el dueño");
    await userEvent.click(dialog.getByRole("button", LIFT));

    expect(await screen.findByText("Esa suspensión ya se había levantado.")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText(/^Reservas suspendidas/)).toBeNull());
  });

  it("si falla, el diálogo sigue abierto con la nota escrita", async () => {
    const { dialog } = await lifting({ lift: () => json(500, { code: "internal_error", status: 500, title: "Algo falló" }) });
    const note = dialog.getByLabelText("¿Qué revisaste? (obligatorio)");
    await userEvent.type(note, "Hablé con el dueño");
    await userEvent.click(dialog.getByRole("button", LIFT));

    expect(await dialog.findByText("Algo falló")).toBeInTheDocument();
    expect(note).toHaveValue("Hablé con el dueño");
  });

  it("sin cuenta no promete avisarle al cliente", async () => {
    const { dialog } = await lifting({ account: null });
    expect(dialog.getByText("Podrá volver a pedir y la cuenta de órdenes falsas empieza de cero.")).toBeInTheDocument();
  });
});
