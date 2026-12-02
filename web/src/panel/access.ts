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
