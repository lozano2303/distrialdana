import type { Me } from "../session/SessionProvider";

/** Una sección del panel y los roles que entran (12-ux-ui/navigation-map.md#matriz-de-acceso). */
export interface PanelSection {
  to: string;
  label: string;
  description: string;
  roles: string[];
}

// Solo las secciones que ya tienen pantalla; las demás se suman cuando existan
export const PANEL_SECTIONS: PanelSection[] = [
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
    to: "clientes/registros",
    label: "Registros de clientes",
    description: "Los negocios que se registraron: cruzarlos con el ERP y aprobarlos con un botón, pasarlos a cartera o rechazarlos.",
    roles: ["admin", "sales_advisor", "billing"],
  },
  {
    to: "clientes/cambios-erp",
    label: "Cambios para el ERP",
    description: "Clientes nuevos y datos que cambiaron: descargarlos para Excel y marcarlos como cargados.",
    roles: ["admin", "billing"],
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

/** Revisar los registros del negocio: asesores, cartera y el administrador (HU-CUS-002). */
export function canReviewRegistrations(me: Me): boolean {
  return hasAnyRole(me, ["admin", "sales_advisor", "billing"]);
}

/** La lista de cambios para el ERP es de cartera y del administrador (HU-CUS-002 CA8). */
export function canExportErpChanges(me: Me): boolean {
  return hasAnyRole(me, ["admin", "billing"]);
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
