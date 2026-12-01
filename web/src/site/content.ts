// El contenido de las páginas de la empresa (inicio, Nosotros y Contacto), en un solo lugar.
//
// TODO son DATOS DE EJEMPLO: cifras, direcciones, teléfonos, años y textos inventados para ver el diseño del
// prototipo. No son los de la empresa. Se cambian aquí cuando la gerencia apruebe los reales; las pantallas no cambian.

export type Stat = { value: string; label: string };

export const stats: Stat[] = [
  { value: "+25", label: "Años de trayectoria" },
  { value: "3", label: "Líneas de producto" },
  { value: "+1.000", label: "Referencias" },
  { value: "4", label: "Agencias" },
];

export type ProductLine = { name: string; description: string };

export const productLines: ProductLine[] = [
  { name: "Confitería", description: "Dulces, chocolates, chicles y gomas para la vitrina de tu tienda." },
  { name: "Alimentos", description: "Granos, condimentos y salsas para la despensa de todos los días." },
  { name: "Aseo", description: "Cuidado personal y limpieza del hogar en presentaciones para revender." },
];

export const aboutSummary =
  "Distrialdana es una distribuidora mayorista de consumo masivo. Llevamos confitería, alimentos y productos de aseo " +
  "a tiendas, supermercados y droguerías de la región, con agencias cerca de cada zona que atendemos.";

export type InfoItem = { label: string; value: string };

export const companyInfo: InfoItem[] = [
  { label: "Nombre comercial", value: "Distrialdana" },
  { label: "Razón social", value: "Empresa de Ejemplo S. A. S." },
  { label: "NIT", value: "000.000.000-0" },
  { label: "Actividad", value: "Comercio al por mayor de consumo masivo" },
  { label: "Sede principal", value: "Calle 00 # 00-00, Ciudad Ejemplo" },
  { label: "Agencias", value: "Centro · Norte · Sur · Oriente" },
];

export type ModelStep = { label: string; detail: string; icon: "factory" | "truck" | "store" | "person"; highlight?: boolean };

export const businessModel: ModelStep[] = [
  { label: "Fabricantes", detail: "Marcas nacionales e internacionales", icon: "factory" },
  { label: "Distrialdana", detail: "Distribución mayorista regional", icon: "truck", highlight: true },
  { label: "Comercios", detail: "Tiendas, supermercados y droguerías", icon: "store" },
  { label: "Consumidor", detail: "La gente de la región", icon: "person" },
];

export type Zone = { name: string; detail: string };

export const coverage: Zone[] = [
  { name: "Zona Centro", detail: "Sede principal y bodega" },
  { name: "Zona Norte", detail: "Agencia Norte" },
  { name: "Zona Sur", detail: "Agencia Sur" },
  { name: "Zona Oriente", detail: "Agencia Oriente" },
];

export type Milestone = { year: string; title: string; summary: string; detail: string };

export const milestones: Milestone[] = [
  {
    year: "1998",
    title: "El comienzo",
    summary: "Una bodega pequeña y un camión.",
    detail: "La empresa arranca atendiendo tiendas de barrio con pocas referencias de confitería.",
  },
  {
    year: "2006",
    title: "Bodega propia",
    summary: "Más espacio para crecer.",
    detail: "Con bodega propia llegan las líneas de alimentos y aseo, y la flota pasa a cinco vehículos.",
  },
  {
    year: "2014",
    title: "Nuevas agencias",
    summary: "Más cerca de cada zona.",
    detail: "Se abren las agencias Norte y Sur para entregar más rápido fuera de la ciudad principal.",
  },
  {
    year: "2026",
    title: "La plataforma",
    summary: "Pedidos y cotizaciones en línea.",
    detail: "Los clientes empiezan a ver el catálogo, cotizar y seguir sus pedidos desde la web.",
  },
];

export type Value = { name: string; text: string };

export const values: Value[] = [
  { name: "Seriedad", text: "Lo que acordamos con un cliente, lo cumplimos." },
  { name: "Cumplimiento", text: "El pedido llega completo y a tiempo." },
  { name: "Honestidad", text: "Precios y condiciones claros desde el principio." },
  { name: "Crecimiento", text: "Si a nuestros clientes les va bien, a nosotros también." },
];

export type Agency = {
  id: string;
  zone: string;
  name: string;
  main?: boolean;
  address: string;
  phone: string;
  hours: string[];
};

export const agencies: Agency[] = [
  {
    id: "centro",
    zone: "Zona Centro",
    name: "Sede principal",
    main: true,
    address: "Calle 00 # 00-00, Ciudad Ejemplo",
    phone: "(000) 000 0000",
    hours: ["Lunes a viernes · 8:00 a. m. a 6:00 p. m.", "Sábados · 8:00 a. m. a 12:00 m."],
  },
  {
    id: "norte",
    zone: "Zona Norte",
    name: "Agencia Norte",
    address: "Carrera 11 # 11-11, Municipio Norte",
    phone: "(000) 000 0001",
    hours: ["Lunes a viernes · 7:30 a. m. a 5:30 p. m.", "Sábados · 8:00 a. m. a 12:00 m."],
  },
  {
    id: "sur",
    zone: "Zona Sur",
    name: "Agencia Sur",
    address: "Calle 22 # 22-22, Municipio Sur",
    phone: "(000) 000 0002",
    hours: ["Lunes a viernes · 8:00 a. m. a 6:00 p. m."],
  },
  {
    id: "oriente",
    zone: "Zona Oriente",
    name: "Agencia Oriente",
    address: "Avenida 33 # 33-33, Municipio Oriente",
    phone: "(000) 000 0003",
    hours: ["Lunes a viernes · 8:00 a. m. a 5:00 p. m.", "Sábados · 8:00 a. m. a 12:00 m."],
  },
];
