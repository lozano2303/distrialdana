import { useQuery, useQueryClient } from "@tanstack/react-query";
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { useLocation, useNavigate } from "react-router";

import { api, problemOf } from "../api/api";
import { catalogKeys, productPageQuery } from "../catalog/queries";
import { customerKeys, myRegistrationQuery } from "../customers/queries";
import { live } from "../notifications/liveTopics";
import { isCustomer } from "../panel/access";
import { quoteKeys, type Quote } from "../quotes/queries";
import { useSession } from "../session/SessionProvider";
import { BlockedDialog } from "./Blocked";
import { BranchDialog } from "./Branch";
import { CartNotice, type Notice } from "./CartNotice";
import { accessOf, adjustmentText, cartQuery, cartState, heldBoxes, problemText, versionOf, type Adjustment, type Cart, type CartProblem, type CartState } from "./queries";

/** Lo que se agrega. La tarjeta no siempre sabe cuál es su única presentación: en ese caso va null y se busca. */
export interface ToAdd {
  presentationId: string | null;
  slug: string;
  boxes: number;
}

interface CartApi {
  /** Si se le muestran los botones de agregar: a los clientes y a quien no ha ingresado. Al personal, no. */
  canShop: boolean;
  /** Undefined sin sesión de cliente, o mientras llega. */
  state: CartState | undefined;
  /** Por qué no llegó el carrito. */
  error: unknown;
  /** La agencia de la sucursal escogida, para las cajas del catálogo. {@code ready} cuando ya se sabe si hay. */
  agency: { id: number | undefined; ready: boolean };
  /** Lo que ajustó el último cambio porque no alcanzaban las cajas. */
  adjustments: Adjustment[];
  add(what: ToAdd): Promise<void>;
  /** Cada cambio dice si quedó hecho; si no, el porqué ya se mostró. */
  setBoxes(presentationId: string, boxes: number): Promise<boolean>;
  /** Dice por qué no sirve lo que escribió en las cajas (CA4). */
  rejectBoxes(): void;
  remove(presentationId: string, productName: string): Promise<boolean>;
  clear(): Promise<boolean>;
  reserve(): Promise<boolean>;
  /**
   * Lo envía para cotizar (HU-QUO-002). Devuelve a dónde ir: al detalle, o a Mis cotizaciones si se cayó la conexión y
   * sí llegó. Null si no se envió; el porqué ya se mostró.
   */
  submit(): Promise<{ to: string; quote?: Quote } | null>;
  /** Vuelve a pedirlo, si algo en vivo dice que cambió. */
  refresh(): void;
  /** Devuelve por qué no se pudo: la ventana taparía el aviso de abajo. */
  chooseBranch(customerId: string): Promise<string | null>;
  askBranch(): void;
}

const CartContext = createContext<CartApi | null>(null);

type Answer = Promise<{ data?: Cart; error?: unknown; response: Response }>;
type Open = { kind: "blocked" } | { kind: "branch"; then?: ToAdd } | null;

/** El worker borra lo vencido y el reloj del servidor manda: se pregunta un instante después de vencer. */
const AFTER_EXPIRY = 250;

/**
 * El carrito del cliente en toda la web (HU-QUO-001, 12-ux-ui/cart.md). Los cambios van uno después del otro, cada uno
 * con la versión que dejó el anterior. Si otra pestaña lo cambió (412), se recarga y se hace el cambio sobre lo nuevo.
 */
export function CartProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const { session } = useSession();
  const userId = session.status === "authenticated" && isCustomer(session.me) ? session.me.userId : null;
  const query = useQuery({ ...cartQuery(userId ?? ""), enabled: userId !== null });
  const state = userId === null ? undefined : query.data;
  const [adjustments, setAdjustments] = useState<Adjustment[]>([]);
  const [notice, setNotice] = useState<Notice | null>(null);
  const [open, setOpen] = useState<Open>(null);
  const queue = useRef<Promise<unknown>>(Promise.resolve());

  // Al vencer se liberan las cajas: cambia el carrito y también lo que se ve disponible
  const expiresAt = state?.expiresAt ?? null;
  useEffect(() => {
    if (expiresAt === null || userId === null) return;
    const timer = setTimeout(
      () => {
        void queryClient.invalidateQueries({ queryKey: cartQuery(userId).queryKey });
        void queryClient.invalidateQueries({ queryKey: catalogKeys.productPages });
      },
      Math.max(0, expiresAt - Date.now()) + AFTER_EXPIRY,
    );
    return () => clearTimeout(timer);
  }, [expiresAt, userId, queryClient]);

  // El carrito en las demás pestañas y equipos. Va detrás de los cambios de esta, que ya saben su versión
  useEffect(() => {
    if (userId === null) return;
    const { queryKey } = cartQuery(userId);
    return live.listen<{ version: number }>(
      "/user/queue/cart",
      ({ version }) =>
        void queue.current.then(() => {
          const known = queryClient.getQueryData(queryKey);
          if (known && versionOf(known) < version) void queryClient.invalidateQueries({ queryKey });
        }),
      () => {
        void queryClient.invalidateQueries({ queryKey });
        void queryClient.invalidateQueries({ queryKey: catalogKeys.productPages });
      },
    );
  }, [userId, queryClient]);

  const change = useCallback(
    (send: (current: CartState, ifMatch: { "If-Match": string }) => Answer): Promise<CartState> => {
      const options = cartQuery(userId ?? "");
      const job = queue.current.then(async () => {
        for (let attempt = 0; ; attempt++) {
          // Una consulta que venga en camino traería el carrito de antes del cambio
          await queryClient.cancelQueries({ queryKey: options.queryKey });
          const known = attempt === 0 ? queryClient.getQueryData(options.queryKey) : undefined;
          const current = known ?? (await queryClient.fetchQuery({ ...options, staleTime: 0 }));
          const { data, error, response } = await send(current, { "If-Match": current.etag });
          if (data) {
            const next = cartState(data, response);
            queryClient.setQueryData(options.queryKey, next);
            setAdjustments(data.adjustments);
            // Con la conexión en vivo, las cajas nuevas del producto que está viendo llegan solas
            if (!live.online) void queryClient.invalidateQueries({ queryKey: catalogKeys.productPages });
            // Las listas traen muchas páginas: se vuelven a pedir cuando se abran, no con cada caja
            void queryClient.invalidateQueries({ queryKey: catalogKeys.productLists, refetchType: "none" });
            return next;
          }
          if (response.status === 412 && attempt < 2) continue;
          const problem = problemOf(error);
          if (response.status === 409 || response.status === 404) {
            void queryClient.invalidateQueries({ queryKey: options.queryKey });
            void queryClient.invalidateQueries({ queryKey: catalogKeys.productPages });
            void queryClient.invalidateQueries({ queryKey: customerKeys.mine });
          }
          throw problem;
        }
      });
      queue.current = job.catch(() => undefined);
      return job;
    },
    [queryClient, userId],
  );

  const value = useMemo((): CartApi => {
    const fail = (error: unknown, held = 0) => setNotice({ tone: "error", text: problemText(problemOf(error) as CartProblem, held), path: pathname });
    const attempt = async (job: Promise<CartState>, done?: (next: CartState) => void) => {
      setNotice(null);
      try {
        const next = await job;
        done?.(next);
        return true;
      } catch (error) {
        fail(error);
        return false;
      }
    };

    /** Suma las cajas a lo que ya tenía. */
    const put = async ({ presentationId, slug, boxes }: ToAdd) => {
      let held = 0;
      try {
        const id = presentationId ?? (await queryClient.fetchQuery(productPageQuery(slug, true, state?.cart.branch?.agencyId)))?.presentations[0]?.presentationId;
        if (!id) return;
        const next = await change((current, header) => {
          held = heldBoxes(current.cart, id);
          const before = current.cart.items.find((item) => item.presentationId === id)?.boxes ?? 0;
          return api.quotes.PUT("/carts/me/items/{presentationId}", { params: { path: { presentationId: id }, header }, body: { boxes: before + boxes } });
        });
        setNotice({ tone: "ok", text: ["Agregado al carrito.", ...next.cart.adjustments.map(adjustmentText)].join(" "), path: pathname, toCart: true });
      } catch (error) {
        if (problemOf(error).code === "branch_required") setOpen({ kind: "branch", then: { presentationId, slug, boxes } });
        else fail(error, held);
      }
    };

    return {
      canShop: session.status === "anonymous" || userId !== null,
      state,
      error: userId !== null && !query.data ? query.error : null,
      agency: { id: state?.cart.branch?.agencyId, ready: userId === null || !query.isPending },
      adjustments,
      async add(what) {
        if (userId === null) return navigate("/ingresar");
        setNotice(null);
        try {
          const { blocked, branches } = accessOf(await queryClient.fetchQuery(myRegistrationQuery));
          if (blocked) return setOpen({ kind: "blocked" });
          const { cart } = queryClient.getQueryData(cartQuery(userId).queryKey) ?? (await queryClient.fetchQuery(cartQuery(userId)));
          // Con una sola, la escoge el servidor; con varias, o si la escogida ya no puede pedir, se pregunta
          if (cart.branch ? !cart.branch.canReserve : branches.length > 1) return setOpen({ kind: "branch", then: what });
        } catch (error) {
          return fail(error);
        }
        await put(what);
      },
      async setBoxes(presentationId, boxes) {
        let held = 0;
        let seen: number | undefined;
        setNotice(null);
        try {
          await change((current, header) => {
            const before = current.cart.items.find((item) => item.presentationId === presentationId)?.boxes;
            held = heldBoxes(current.cart, presentationId);
            // Si otra pestaña lo cambió, se aplica la misma diferencia sobre lo nuevo; si lo quitó, no vuelve a entrar
            if (before === undefined) return api.quotes.DELETE("/carts/me/items/{presentationId}", { params: { path: { presentationId }, header } });
            seen ??= before;
            return api.quotes.PUT("/carts/me/items/{presentationId}", {
              params: { path: { presentationId }, header },
              body: { boxes: Math.max(1, before + boxes - seen) },
            });
          });
          return true;
        } catch (error) {
          fail(error, held);
          return false;
        }
      },
      rejectBoxes: () => setNotice({ tone: "error", text: "Escribe un número entero de cajas, mayor que cero.", path: pathname }),
      remove: (presentationId, productName) =>
        attempt(
          change((_, header) => api.quotes.DELETE("/carts/me/items/{presentationId}", { params: { path: { presentationId }, header } })),
          () => setNotice({ tone: "ok", text: `Quitamos ${productName}.`, path: pathname }),
        ),
      clear: () => attempt(change((_, header) => api.quotes.DELETE("/carts/me/items", { params: { header } }))),
      reserve: () =>
        attempt(
          change((_, header) => api.quotes.POST("/carts/me/reserve", { params: { header } })),
          // Si hubo ajustes, lo dice el recuadro del carrito
          ({ cart }) => cart.adjustments.length === 0 && setNotice({ tone: "ok", text: "Volvimos a apartar tus cajas.", path: pathname }),
        ),
      async chooseBranch(customerId) {
        const then = open?.kind === "branch" ? open.then : undefined;
        setNotice(null);
        try {
          const next = await change((_, header) => api.quotes.PUT("/carts/me/branch", { params: { header }, body: { customerId } }));
          setOpen(null);
          // En el carrito los ajustes salen arriba de la lista
          const text = next.cart.adjustments.map(adjustmentText).join(" ");
          if (text && pathname !== "/carrito") setNotice({ tone: "ok", text, path: pathname, toCart: true });
        } catch (error) {
          return problemText(problemOf(error) as CartProblem);
        }
        if (then) await put(then);
        return null;
      },
      async submit() {
        if (userId === null) return null;
        setNotice(null);
        const options = cartQuery(userId);
        // Detrás de los cambios que vengan en camino, con la versión que dejaron; sin reintentar si otra pestaña lo cambió
        const job = queue.current.then(async () => {
          await queryClient.cancelQueries({ queryKey: options.queryKey });
          const current = queryClient.getQueryData(options.queryKey) ?? (await queryClient.fetchQuery({ ...options, staleTime: 0 }));
          return api.quotes.POST("/carts/me/submit", { params: { header: { "If-Match": current.etag } } });
        });
        queue.current = job.catch(() => undefined);
        const afterwards = () => {
          void queryClient.invalidateQueries({ queryKey: options.queryKey });
          void queryClient.invalidateQueries({ queryKey: quoteKeys.all });
        };
        let answer: Awaited<typeof job>;
        try {
          answer = await job;
        } catch {
          // No se sabe si llegó: si el carrito quedó vacío, sí. Nunca quedan dos, porque se envía con la versión
          afterwards();
          const now = await queryClient.fetchQuery({ ...options, staleTime: 0 }).catch(() => null);
          if (now && now.cart.items.length === 0) return { to: "/cotizaciones" };
          setNotice({ tone: "error", text: "No pudimos enviar tu solicitud. Revisa tu conexión y vuelve a intentarlo.", path: pathname });
          return null;
        }
        const { data, error, response } = answer;
        afterwards();
        if (data) {
          setAdjustments([]);
          void queryClient.invalidateQueries({ queryKey: catalogKeys.productPages });
          return { to: `/cotizaciones/${data.quoteId}`, quote: data };
        }
        const problem = problemOf(error) as CartProblem;
        if (response.status === 412) {
          setNotice({ tone: "error", text: "Tu carrito cambió en otra pestaña. Revísalo y vuelve a enviarlo.", path: pathname });
        } else if (problem.code === "cart_not_available") {
          // El servidor lo dejó igual: se vuelve a reservar lo que haya, con los avisos de siempre, y el cliente decide
          await change((_, header) => api.quotes.POST("/carts/me/reserve", { params: { header } })).catch(() => undefined);
          setNotice({ tone: "error", text: "Algunas cajas ya no están. Revisa tu carrito y vuelve a enviarlo.", path: pathname });
        } else if (problem.code === "branch_required") {
          setOpen({ kind: "branch" });
        } else {
          fail(error);
        }
        return null;
      },
      askBranch: () => setOpen({ kind: "branch" }),
      refresh: () => void queryClient.invalidateQueries({ queryKey: cartQuery(userId ?? "").queryKey }),
    };
  }, [adjustments, change, navigate, open, pathname, query.data, query.error, query.isPending, queryClient, session.status, state, userId]);

  return (
    <CartContext.Provider value={value}>
      {children}
      {userId !== null && open?.kind === "blocked" && <BlockedDialog onClose={() => setOpen(null)} />}
      {userId !== null && open?.kind === "branch" && <BranchDialog onClose={() => setOpen(null)} />}
      {/* Un error es de la página donde pasó */}
      <CartNotice notice={notice?.tone === "error" && notice.path !== pathname ? null : notice} onClose={() => setNotice(null)} />
    </CartContext.Provider>
  );
}

export function useCart(): CartApi {
  const value = useContext(CartContext);
  if (!value) throw new Error("useCart va dentro de CartProvider");
  return value;
}
