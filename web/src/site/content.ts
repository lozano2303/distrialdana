// El contenido de las páginas de la empresa (inicio, Nosotros y Contacto), en un solo lugar.
//
// Sale de la propuesta web de la fase 1, que aprobó el jefe inmediato (2 dic 2026). Si un dato cambia, se cambia
// aquí; las pantallas no cambian. Lo que cambia con la operación (aliados, productos, stock, municipios de cada
// agencia) no va aquí: sale de la API.

export const company = {
  tradeName: "Distrialdana",
  legalName: "Distribuciones Aldana y Cía. S. en C.",
  founded: "1972",
  hometown: "Neiva, Huila",
};

/** Los canales de servicio al cliente: los mismos en Nosotros, las políticas y el pie. */
export const serviceChannels = {
  email: "sercliente@distrialdana.co",
  phone: "(8) 863 0648",
  mobile: "315 323 6092",
};

export type Stat = { value: string; label: string };

export const stats: Stat[] = [
  { value: "1972", label: "Año de fundación" },
  { value: "+50", label: "Años de trayectoria" },
  { value: "4", label: "Departamentos" },
  { value: "4", label: "Sedes y agencias" },
];

/** Las tres líneas del catálogo (05-catalog): el slug es el de la URL, /catalogo/{slug}. */
export type ProductLine = { name: string; slug: string; description: string };

export const productLines: ProductLine[] = [
  { name: "Confitería", slug: "confiteria", description: "Gomitas, chicles y caramelos." },
  { name: "Comida", slug: "comida", description: "Condimentos, salsas y granos." },
  { name: "Aseo", slug: "aseo", description: "Aseo personal, del hogar y cuidado femenino." },
];

export const aboutSummary =
  "Distribuciones Aldana y Cía. S. en C., conocida como Distrialdana, es una empresa colombiana fundada en 1972 en " +
  "Neiva, Huila, por José Absalón Aldana Grisales (Q. E. P. D.). Con más de cincuenta años de trayectoria, es hoy una " +
  "de las distribuidoras mayoristas más consolidadas del sur de Colombia. Operamos en Huila, Caquetá, Tolima y " +
  "Putumayo, con sede principal en el Parque Industrial Palermo y agencias en Florencia, Ibagué y Puerto Asís.";

export type InfoItem = { label: string; value: string };

export const companyInfo: InfoItem[] = [
  { label: "Nombre legal", value: "Distribuciones Aldana y Cía. S. en C." },
  { label: "Nombre comercial", value: "Distrialdana" },
  { label: "NIT", value: "891.100.827-6" },
  { label: "Tipo societario", value: "Sociedad en comandita simple" },
  { label: "Actividad principal", value: "Comercio al por mayor no especializado (CIIU 4690)" },
  { label: "Matrícula", value: "19 de octubre de 1972" },
  { label: "Sede principal", value: "Parque Industrial Palermo, Bodega E-2, Vereda Oriente, Palermo, Huila" },
  { label: "Agencias", value: "Florencia (Caquetá) · Ibagué (Tolima) · Puerto Asís (Putumayo)" },
];

export type ModelStep = { label: string; detail: string; icon: "factory" | "truck" | "store" | "person"; highlight?: boolean };

export const businessModel: ModelStep[] = [
  { label: "Fabricante", detail: "Marcas nacionales e internacionales", icon: "factory" },
  { label: "Distrialdana", detail: "Distribución mayorista regional", icon: "truck", highlight: true },
  { label: "Comercios", detail: "Tiendas, supermercados y droguerías", icon: "store" },
  { label: "Consumidor", detail: "Cliente final de la región", icon: "person" },
];

export type Zone = { name: string; detail: string };

export const coverage: Zone[] = [
  { name: "Huila", detail: "Neiva · Palermo · Pitalito · Garzón · La Plata · Campoalegre · Gigante · Rivera · San Agustín y más municipios" },
  { name: "Caquetá", detail: "Florencia y municipios del departamento" },
  { name: "Tolima", detail: "Ibagué y municipios del departamento" },
  { name: "Putumayo", detail: "Puerto Asís y municipios del departamento" },
];

export type Milestone = { year: string; title: string; summary: string; detail: string };

export const milestones: Milestone[] = [
  {
    year: "1972",
    title: "El comienzo",
    summary: "Inicio de operaciones en Neiva, Huila.",
    detail:
      "José Absalón Aldana Grisales funda Distribuciones Aldana y Cía. S. en C. el 19 de octubre de 1972 en un pequeño " +
      "local arrendado en Neiva. Desde el primer día, la seriedad y el cumplimiento definen el carácter de la empresa y " +
      "sientan las bases de lo que se convertiría en una distribuidora referente del sur de Colombia.",
  },
  {
    year: "1979",
    title: "Infraestructura propia",
    summary: "Bodegas propias en el barrio Las Granjas, Neiva.",
    detail:
      "Siete años después de su fundación, Distrialdana da un paso decisivo hacia la consolidación: construye sus " +
      "propias bodegas en el barrio Las Granjas de Neiva. Dejar atrás el local arrendado es la primera gran muestra de " +
      "crecimiento y de visión de largo plazo de la empresa.",
  },
  {
    year: "2018",
    title: "Gran expansión",
    summary: "Nuevas bodegas en el Parque Industrial Palermo.",
    detail:
      "Distrialdana construye y pone en operación nuevas bodegas en el Parque Industrial Palermo, Bodega E-2, Vereda " +
      "Oriente, Palermo, Huila. Esta infraestructura moderna es hoy la sede principal y permite atender con más " +
      "capacidad y eficiencia a toda la región.",
  },
  {
    year: "Hoy",
    title: "Presencia regional consolidada",
    summary: "Agencias en Florencia, Ibagué y Puerto Asís.",
    detail:
      "Con más de 50 años de trayectoria, Distrialdana opera desde su sede en Palermo y tiene agencias en Florencia " +
      "(Caquetá), Ibagué (Tolima) y Puerto Asís (Putumayo). Cubre una extensa red de municipios en cuatro departamentos, " +
      "con su modelo de distribuidor multimarca y el compromiso con la seriedad, el cumplimiento y la honestidad que la " +
      "caracterizan desde 1972.",
  },
];

export type Value = { name: string; text: string };

export const values: Value[] = [
  { name: "Seriedad", text: "Cinco décadas operando con formalidad y responsabilidad empresarial." },
  { name: "Cumplimiento", text: "Honramos nuestros compromisos con aliados, clientes y proveedores." },
  { name: "Honestidad", text: "Trato comercial transparente como pilar de cada relación de negocio." },
  { name: "Crecimiento", text: "De un local arrendado en Neiva a cuatro departamentos cubiertos." },
  { name: "Pasión", text: "Cada entrega refleja el trabajo de un equipo que cree en lo que hace." },
  { name: "Excelencia", text: "Estándares altos en logística, servicio y relación con el cliente." },
];

export type Agency = {
  id: string;
  zone: string;
  name: string;
  main?: boolean;
  address: string;
  /** Sin teléfono propio publicado: se muestran los canales de servicio al cliente. */
  phone?: string;
  hours: string[];
};

const usualHours = ["Lunes a viernes · 8:00 a. m. a 6:00 p. m.", "Sábados · 8:00 a. m. a 12:00 m."];

export const agencies: Agency[] = [
  {
    id: "palermo",
    zone: "Huila",
    name: "Palermo",
    main: true,
    address: "Parque Industrial Palermo, Bodega E-2, Vereda Oriente, Palermo, Huila",
    phone: serviceChannels.phone,
    hours: usualHours,
  },
  { id: "florencia", zone: "Caquetá", name: "Florencia", address: "Florencia, Caquetá", hours: usualHours },
  { id: "ibague", zone: "Tolima", name: "Ibagué", address: "Ibagué, Tolima", hours: usualHours },
  { id: "puerto-asis", zone: "Putumayo", name: "Puerto Asís", address: "Puerto Asís, Putumayo", hours: usualHours },
];
