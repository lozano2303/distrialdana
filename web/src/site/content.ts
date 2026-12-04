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

export const companyNit = "891.100.827-6";

export type InfoItem = { label: string; value: string };

/** Los datos de registro de la empresa: en Nosotros, en el aviso legal y en los datos estructurados. */

export const companyInfo: InfoItem[] = [
  { label: "Nombre legal", value: "Distribuciones Aldana y Cía. S. en C." },
  { label: "Nombre comercial", value: "Distrialdana" },
  { label: "NIT", value: companyNit },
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
  phones: string[];
  hours: string[];
  /** El mapa de Google de la sede, como en la propuesta (enlace "embed"). */
  mapUrl: string;
};

const usualHours = ["Lunes a viernes · 8:00 a. m. a 6:00 p. m.", "Sábados · 8:00 a. m. a 12:00 m."];

export const agencies: Agency[] = [
  {
    id: "palermo",
    zone: "Huila",
    name: "Palermo",
    main: true,
    address: "Parque Industrial Palermo, Bodega E-2, Vereda Oriente, Palermo, Huila",
    phones: [serviceChannels.phone, "317 370 5756"],
    hours: usualHours,
    mapUrl:
      "https://www.google.com/maps/embed?pb=!1m18!1m12!1m3!1d3984.601626735231!2d-75.31420895305787!3d2.930259391820345!2m3!1f0!2f0!3f0!3m2!1i1024!2i768!4f13.1!3m3!1m2!1s0x8e3b7458d40140bf%3A0x845d671168d8acb!2sDISTRIBUCIONES%20ALDANA%20%26%20CIA.%20S.%20EN%20C.!5e0!3m2!1ses-419!2sco!4v1789221483983!5m2!1ses-419!2sco",
  },
  {
    id: "florencia",
    zone: "Caquetá",
    name: "Florencia",
    address: "Carrera 9A n.° 7-38, barrio La Estrella, Florencia, Caquetá",
    phones: ["317 331 5813"],
    hours: usualHours,
    mapUrl:
      "https://www.google.com/maps/embed?pb=!1m18!1m12!1m3!1d249.26498084566492!2d-75.60748985823837!3d1.6118147590168934!2m3!1f0!2f0!3f0!3m2!1i1024!2i768!4f13.1!3m3!1m2!1s0x8e244f0014296083%3A0x5dcc3525b969ac27!2sDISTRIBUCIONES%20ALDANA%20FLORENCIA!5e0!3m2!1ses-419!2sco!4v1789221859181!5m2!1ses-419!2sco",
  },
  {
    id: "ibague",
    zone: "Tolima",
    name: "Ibagué",
    address: "Carrera 14 n.° 134 A-47, barrio El Salado, Ibagué, Tolima",
    phones: ["317 368 3293"],
    hours: usualHours,
    mapUrl:
      "https://www.google.com/maps/embed?pb=!1m18!1m12!1m3!1d994.4486779335463!2d-75.15369154263787!3d4.449258211620631!2m3!1f0!2f0!3f0!3m2!1i1024!2i768!4f13.1!3m3!1m2!1s0x8e38cf49e91ab85b%3A0xa45472f859679cfc!2sDISTRIBUCIONES%20ALDANA%20Y%20CIA.%20S.%20EN%20C.%20IBAGUE!5e0!3m2!1ses-419!2sco!4v1789222083631!5m2!1ses-419!2sco",
  },
  {
    id: "puerto-asis",
    zone: "Putumayo",
    name: "Puerto Asís",
    address: "Calle 10 n.° 31-43, Puerto Asís, Putumayo",
    phones: ["317 370 5756"],
    hours: usualHours,
    mapUrl:
      "https://www.google.com/maps/embed?pb=!1m18!1m12!1m3!1d997.4174013034022!2d-76.49433924360886!3d0.49469781938225005!2m3!1f0!2f0!3f0!3m2!1i1024!2i768!4f13.1!3m3!1m2!1s0x8e2878d942455031%3A0xa4db66d55ce7d94e!2sDISTRIALDANA%20-%20DISTRIBUCIONES%20ALDANA!5e0!3m2!1ses-419!2sco!4v1789221659274!5m2!1ses-419!2sco",
  },
];
