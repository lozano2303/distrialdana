import type { Me } from "../session/SessionProvider";

/** Una sección del panel y los roles que entran (12-ux-ui/navigation-map.md#matriz-de-acceso). */
export interface PanelSection {
  to: string;
  label: string;
  description: string;
  roles: string[];
  /** Marcada solo en su propia ruta, no en las de las secciones que cuelgan de ella. */
  end?: boolean;
}

// Solo las secciones que ya tienen pantalla; las demás se suman cuando existan
export const PANEL_SECTIONS: PanelSection[] = [
  {
    to: "cotizaciones",
    label: "Cotizaciones",
    description: "Las solicitudes de los clientes: tomarlas, ponerles precio y enviarlas.",
    roles: ["admin", "sales_advisor"],
  },
  {
    to: "ubicaciones",
    label: "Ubicaciones",
    description: "Las agencias, los municipios que atiende cada una y qué agencia le toca a un municipio.",
    roles: ["admin", "sales_advisor", "merchandiser"],
  },
  {
    to: "catalogo",
    label: "Catálogo",
    description: "Productos, aliados y marcas, y la clasificación. Lo que se desactiva sale del catálogo público.",
    roles: ["admin"],
  },
  {
    to: "clientes",
    label: "Clientes",
    description: "Buscar clientes por nombre o código, con su agencia y su estado. Los datos vienen del ERP.",
    roles: ["admin", "sales_advisor"],
    end: true,
  },
  {
    to: "clientes/registros",
    label: "Registros de clientes",
    description: "Los negocios que se registraron: cruzarlos con el ERP y aprobarlos con un botón, pasarlos a cartera o rechazarlos. También los cambios que piden después.",
    roles: ["admin", "sales_advisor", "billing"],
  },
  {
    to: "clientes/cambios-erp",
    label: "Cambios para el ERP",
    description: "Clientes nuevos y datos que cambiaron: descargarlos para Excel y marcarlos como cargados.",
    roles: ["admin", "billing"],
  },
  {
    to: "erp/importaciones",
    label: "Importaciones del ERP",
    description: "Subir los reportes del ERP en Excel y revisar lo que se cargó, fila por fila.",
    roles: ["admin"],
  },
  { to: "usuarios", label: "Usuarios", description: "Buscar cuentas, asignar roles, cambiar el estado y desbloquear.", roles: ["admin"] },
  { to: "auditoria", label: "Auditoría", description: "Quién cambió qué y cuándo, con el antes y el después.", roles: ["admin"] },
];

export function hasAnyRole(me: Me, roles: string[]): boolean {
  return me.roles.some((role) => roles.includes(role));
}

/** El panel es para las cuentas internas; cada sección pide además sus roles. */
export function canUsePanel(me: Me): boolean {
  return me.userType === "internal";
}

/** Consultar ubicaciones lo hacen asesores y mercaderistas (HU-LOC-001); cambiarlas, solo el administrador. */
export function canSeeLocations(me: Me): boolean {
  return hasAnyRole(me, ["admin", "sales_advisor", "merchandiser"]);
}

export function canEditLocations(me: Me): boolean {
  return hasAnyRole(me, ["admin"]);
}

/** Consultar los clientes: asesores y el administrador; el coordinador de mercadeo cuando exista su rol (HU-CUS-001). */
export function canSeeCustomers(me: Me): boolean {
  return hasAnyRole(me, ["admin", "sales_advisor"]);
}

/** Suspender la cuenta de un cliente o deshabilitar su sucursal desde Clientes: el administrador (HU-CUS-006 y 007). */
export function canManageAccounts(me: Me): boolean {
  return hasAnyRole(me, ["admin"]);
}

/** Revisar los registros del negocio: asesores, cartera y el administrador (HU-CUS-002). */
export function canReviewRegistrations(me: Me): boolean {
  return hasAnyRole(me, ["admin", "sales_advisor", "billing"]);
}

/** La lista de cambios para el ERP es de cartera y del administrador (HU-CUS-002 CA8). */
export function canExportErpChanges(me: Me): boolean {
  return hasAnyRole(me, ["admin", "billing"]);
}

/** Importar los reportes del ERP es del administrador (HU-ERP-001). */
export function canImportErpReports(me: Me): boolean {
  return hasAnyRole(me, ["admin"]);
}

/** Ver las cotizaciones en el panel: asesores y el administrador (HU-QUO-003). */
export function canSeeQuotes(me: Me): boolean {
  return hasAnyRole(me, ["admin", "sales_advisor"]);
}

/** Tomarlas y ponerles precio: solo el asesor comercial; el administrador solo mira (12-ux-ui/quote-pricing.md#reglas). */
export function canTakeQuotes(me: Me): boolean {
  return hasAnyRole(me, ["sales_advisor"]);
}

/** Mi negocio es para las cuentas de cliente. */
export function isCustomer(me: Me): boolean {
  return hasAnyRole(me, ["customer"]);
}

export function sectionsFor(me: Me): PanelSection[] {
  return PANEL_SECTIONS.filter((section) => hasAnyRole(me, section.roles));
}

export const STATUS_LABEL: Record<string, string> = {
  pending_activation: "Sin activar",
  active: "Activa",
  suspended: "Suspendida",
  locked: "Bloqueada",
  inactive: "Inactiva",
};
