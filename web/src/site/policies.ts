// Las políticas corporativas, tal como están en la propuesta web de la fase 1 (aprobada por el jefe inmediato el
// 2 dic 2026). Son textos legales: se copian sin reescribirlos. Si la empresa publica una versión nueva, se cambia
// aquí con su fecha.

import { serviceChannels } from "./content";

export type PolicySection = {
  heading: string;
  /** 3 para un apartado dentro de la sección anterior. */
  level?: 2 | 3;
  paragraphs?: string[];
  items?: string[];
};

export type Policy = {
  slug: string;
  title: string;
  /** El nombre corto, para el pie de página. */
  short: string;
  /**
   * Quién la ve (D3 de las pruebas E2E): las públicas, todos; las del personal, solo una cuenta interna con sesión.
   * Las del personal no salen en el pie ni en el mapa del sitio, y su página no abre por enlace directo para los demás.
   */
  audience: "public" | "staff";
  summary: string;
  effective: string;
  facts: { label: string; value: string }[];
  intro: string[];
  sections: PolicySection[];
};

const signed = (date: string): PolicySection => ({ heading: "Firma", paragraphs: [`Se firma la presente política el ${date}.`] });

const coverage =
  "La presente política aplica para todo el personal de DISTRIBUCIONES ALDANA & CÍA S. EN C. independientemente de su " +
  "vinculación, ya sea en calidad de directos, colaboradores en misión por empresa temporal, contratistas, " +
  "subcontratistas, personal por contrato de aprendizaje, proveedores, clientes y visitantes.";

export const policiesIntro =
  "Distribuciones Aldana y Cía. S. en C. mantiene un firme compromiso con la transparencia, el cumplimiento normativo " +
  "y el bienestar de sus colaboradores, clientes y proveedores. Aquí están nuestras políticas corporativas vigentes.";

export const policies: Policy[] = [
  {
    slug: "datos-personales",
    title: "Tratamiento de datos personales",
    short: "Datos personales",
    audience: "public",
    summary:
      "Directrices para el manejo y protección de la información personal de clientes, empleados y proveedores conforme a la Ley 1581 de 2012.",
    effective: "15 de julio de 2019",
    facts: [
      { label: "Vigencia", value: "15 de julio de 2019" },
      { label: "Marco legal", value: "Ley 1581 de 2012" },
      { label: "Contacto", value: serviceChannels.email },
    ],
    intro: [
      "DISTRIBUCIONES ALDANA Y CÍA. S. EN C., persona jurídica de derecho privado, con ánimo de lucro, constituida como " +
        "Sociedad Comandita Simple, identificada con NIT 891.100.827-6, con domicilio principal en Parque Industrial " +
        "Palermo, Bodega E-2, Vereda Oriente, Palermo, Huila.",
      `Teléfono: ${serviceChannels.phone} - ${serviceChannels.mobile} | Correo: ${serviceChannels.email}`,
    ],
    sections: [
      {
        heading: "I. Introducción",
        paragraphs: [
          "La presente Política de Tratamiento de Protección de Bases de Datos Personales busca establecer las directrices " +
            "para el manejo de la información suministrada por los empleados, clientes y proveedores de DISTRIBUCIONES " +
            "ALDANA Y CÍA. S. EN C., sus agencias, aliados comerciales, financieros y proveedores relacionados o vinculados " +
            "comercialmente, con el fin de ser utilizados para la operación de la empresa, la promoción e información de " +
            "actividades comerciales y asegurar la confidencialidad de la misma.",
        ],
      },
      {
        heading: "II. Principios rectores",
        items: [
          "Finalidad: El tratamiento debe obedecer a una finalidad legítima de acuerdo con la Constitución y la Ley.",
          "Libertad: El tratamiento solo puede ejercerse con el consentimiento previo, expreso e informado del titular.",
          "Veracidad: La información debe ser veraz, completa, exacta, actualizada, comprobable y comprensible.",
          "Transparencia: Garantía del derecho del titular a obtener información sobre sus datos personales.",
          "Seguridad: Medidas técnicas, humanas y administrativas para proteger los registros.",
          "Confidencialidad: Obligación de garantizar la reserva de la información.",
        ],
      },
      {
        heading: "III. Derechos de los titulares",
        paragraphs: ["Los titulares de datos personales tienen derecho a:"],
        items: [
          "Conocer, actualizar y rectificar sus datos personales.",
          "Solicitar prueba de la autorización otorgada.",
          "Ser informado sobre el uso dado a sus datos personales.",
          "Presentar quejas ante la Superintendencia de Industria y Comercio.",
          "Revocar la autorización y/o solicitar la supresión del dato.",
          "Acceder en forma gratuita a sus datos personales.",
        ],
      },
      { heading: "IV. Procedimientos" },
      {
        heading: "Consultas",
        level: 3,
        paragraphs: [
          `Los titulares podrán consultar sus datos dirigiéndose a ${serviceChannels.email} o llamando al ${serviceChannels.phone}. ` +
            "La consulta será atendida en un término máximo de 15 días hábiles.",
        ],
      },
      {
        heading: "Reclamos",
        level: 3,
        paragraphs: [
          "Para solicitar la supresión, corrección o actualización de datos, el titular deberá presentar un reclamo mediante " +
            "comunicación escrita con su identificación, descripción de los hechos y dirección de contacto. El término " +
            "máximo de atención es de 15 días hábiles.",
        ],
      },
      {
        heading: "V. Datos recopilados para clientes y proveedores",
        items: [
          "Tipo y número de documento de identificación (CC, CE, NIT)",
          "Nombres, apellidos o razón social",
          "Direcciones, teléfonos, correos electrónicos",
          "Certificados comerciales y registros mercantiles",
          "Información de pagos y facturación",
        ],
        paragraphs: [
          "Uso de la información: Los datos se utilizan para hacer posible la entrega de productos, elaborar registros " +
            "contables, fines administrativos y comerciales, promoción de productos o servicios, control y prevención de " +
            "fraudes, y cumplimiento de obligaciones legales.",
        ],
      },
      {
        heading: "VI. Seguridad y confidencialidad",
        paragraphs: [
          "DISTRIBUCIONES ALDANA Y CÍA. S. EN C. no comparte ni vende información con personas naturales o jurídicas " +
            "externas no autorizadas. La información personal solo podrá ser suministrada cuando sea necesario para:",
        ],
        items: [
          "Evitar responsabilidad legal",
          "Cumplir con leyes, normativas, citaciones u órdenes judiciales",
          "Cumplir requerimientos de autoridad gubernamental o reguladora",
          "Ejercer derechos o cumplir obligaciones contractuales o legales",
        ],
      },
      {
        heading: "VII. Persona responsable",
        paragraphs: [
          "Representante Legal: José Absalón Aldana Grisales",
          "Encargado de Bases de Datos (Clientes y Proveedores): Erick Oswaldo Gómez Orjuela, Contador",
          `Contacto: ${serviceChannels.email} | ${serviceChannels.phone} | ${serviceChannels.mobile}`,
        ],
      },
      {
        heading: "VIII. Vigencia",
        paragraphs: [
          "La presente política entró en vigencia el 15 de julio de 2019 y se divulgará mediante cartera informativa al " +
            "interior de la empresa, informando a todos los titulares de datos sobre su existencia.",
        ],
      },
    ],
  },
  {
    slug: "acoso-laboral",
    title: "Prevención del acoso laboral",
    short: "Acoso laboral",
    audience: "public",
    summary:
      "Compromisos y procedimientos para prevenir y atender cualquier conducta de acoso laboral a través del Comité de Convivencia Laboral.",
    effective: "15 de agosto de 2021",
    facts: [
      { label: "Vigencia", value: "15 de agosto de 2021" },
      { label: "Ámbito", value: "Todos los colaboradores" },
    ],
    intro: [
      "DISTRIBUCIONES ALDANA & CÍA S. EN C. se compromete a vigilar el cumplimiento de las normas dirigidas a prevenir " +
        "cualquier conducta o comportamiento que implique calificación de acoso laboral, a salvaguardar la información que " +
        "sea recolectada y dar trámite e intervención oportuna a las quejas que radiquen a través del Comité de " +
        "Convivencia Laboral.",
    ],
    sections: [
      {
        heading: "Principios de conducta",
        paragraphs: ["Los siguientes principios deben ser cumplidos por todos los miembros de la empresa:"],
        items: [
          "Velar por el cumplimiento de los valores corporativos.",
          "No interferir en el ejercicio de los derechos del personal para observar sus creencias o prácticas, ni para " +
            "satisfacer sus necesidades relacionadas con la raza, sexo, religión, etnia, edad o cualquier otra condición " +
            "que pueda dar origen a discriminación.",
          "No permitir ningún comportamiento amenazador, abusivo, intimidante, explotador o sexualmente coercitivo, " +
            "incluyendo gestos, lenguaje y contacto físico en el lugar de trabajo.",
        ],
      },
      {
        heading: "Actualización y divulgación",
        paragraphs: [
          "Esta política será publicada, divulgada y actualizada cada vez que la empresa lo considere pertinente. De igual " +
            "manera estará disponible a todas las partes interesadas.",
        ],
      },
      signed("15 de agosto de 2021"),
    ],
  },
  {
    slug: "seguridad-salud-trabajo",
    title: "Seguridad y salud en el trabajo",
    short: "Seguridad y salud en el trabajo",
    audience: "public",
    summary:
      "Sistema de Gestión SG-SST para garantizar el bienestar físico, mental y social de todos los colaboradores, contratistas y visitantes.",
    effective: "15 de agosto de 2021",
    facts: [
      { label: "Vigencia", value: "15 de agosto de 2021" },
      { label: "Sistema", value: "SG-SST" },
    ],
    intro: [
      "DISTRIBUCIONES ALDANA & CÍA S. EN C. es una empresa dedicada a comercializar y distribuir al por mayor y al detal " +
        "bienes de consumo masivo en el centro y sur de Colombia. La compañía se compromete con el desarrollo y el " +
        "fortalecimiento del Sistema de Gestión de la Seguridad y Salud en el Trabajo (SG-SST) a través de la mejora " +
        "continua del ciclo PHVA (Planificar, Hacer, Verificar y Actuar).",
    ],
    sections: [
      {
        heading: "Compromisos de la empresa",
        items: [
          "Identificar los peligros, evaluar y valorar los riesgos, y establecer los respectivos controles.",
          "Cumplir con los requisitos legales aplicables en materia de seguridad y salud en el trabajo.",
          "Proteger la seguridad y salud de todos los trabajadores mediante la mejora continua del SG-SST.",
          "Asignar los recursos necesarios para implementar, mantener y mejorar el Sistema de Gestión.",
          "Asignar y comunicar responsabilidades a los trabajadores en SG-SST dentro del marco de sus funciones.",
          "Implementar y desarrollar el plan estratégico de seguridad vial para disminuir el riesgo vial.",
          "Implementar y desarrollar el plan de vigilancia epidemiológica de acuerdo con la identificación de los riesgos potenciales.",
          "Desarrollar actividades de promoción y prevención enfocadas en hábitos de vida saludable.",
          "Reportar e investigar los incidentes, accidentes y enfermedades laborales.",
          "Comunicar esta política a todos los colaboradores directos, empleados en misión, contratistas, subcontratistas, " +
            "personal por contrato de aprendizaje, proveedores, clientes, visitantes y demás partes interesadas.",
          "Auditar y revisar periódicamente el SG-SST para garantizar su adecuación, eficacia y mejora continua.",
        ],
      },
      {
        heading: "Recursos y responsabilidades",
        paragraphs: [
          "Para el cumplimiento de esta política y el logro de los objetivos propuestos, los directivos de la compañía " +
            "permanentemente orientarán sus esfuerzos y destinarán los recursos físicos, económicos y el talento humano " +
            "requerido para la oportuna identificación, valoración e intervención de los peligros que puedan generar " +
            "accidentes de trabajo, enfermedades laborales y emergencias.",
        ],
      },
      { heading: "Alcance", paragraphs: [coverage] },
      signed("15 de agosto de 2021"),
    ],
  },
  {
    slug: "elementos-proteccion",
    title: "Uso obligatorio de elementos de protección personal",
    short: "Elementos de protección personal",
    audience: "staff",
    summary:
      "Obligatoriedad del uso de los elementos de protección personal (EPP) para resguardar a los trabajadores de los riesgos de su labor.",
    effective: "15 de agosto de 2021",
    facts: [
      { label: "Vigencia", value: "15 de agosto de 2021" },
      { label: "Obligatoriedad", value: "Uso permanente" },
    ],
    intro: [
      "DISTRIBUCIONES ALDANA & CÍA S. EN C., en su búsqueda de la excelencia y protección de sus trabajadores, establece la " +
        "obligatoriedad del uso de elementos de protección personal (EPP) para resguardar a los trabajadores de los " +
        "peligros y riesgos a los que están expuestos en la ejecución de sus actividades laborales.",
    ],
    sections: [
      { heading: "Aspectos fundamentales" },
      {
        heading: "Responsabilidades del trabajador",
        level: 3,
        items: [
          "Es responsabilidad de cada trabajador usar y cuidar sus elementos de protección personal.",
          "En ninguna circunstancia, los funcionarios, contratistas y subcontratistas podrán desempeñar sus actividades sin " +
            "el uso de los Elementos de Protección Personal (EPP).",
          "Todo funcionario, contratista o subcontratista que labore en la empresa está comprometido a preservar su salud " +
            "física y mental y la de sus compañeros, promoviendo las conductas de autocuidado.",
        ],
      },
      {
        heading: "Responsabilidades de la empresa",
        level: 3,
        items: [
          "Capacitar en el uso y cuidado de los elementos y equipos de protección personal.",
          "Inspeccionar periódicamente el uso y estado de los elementos de protección individual.",
          "Reponer inmediatamente el elemento de protección individual cuando estén deteriorados.",
          "Asegurar la asignación de los recursos necesarios para el suministro de elementos y equipos de protección " +
            "individual requeridos, de acuerdo a las especificaciones técnicas.",
        ],
      },
      {
        heading: "Responsabilidad del encargado de SST",
        level: 3,
        paragraphs: [
          "Es responsabilidad del encargado de seguridad y salud en el trabajo verificar el uso correcto y reposición " +
            "oportuna de los elementos y equipos de protección personal del personal a cargo.",
        ],
      },
      signed("15 de agosto de 2021"),
    ],
  },
  {
    slug: "prevencion-sustancias",
    title: "Prevención de consumo de alcohol, sustancias psicoactivas y tabaco",
    short: "Prevención de alcohol y sustancias",
    audience: "staff",
    summary:
      "Prohibiciones sobre el alcohol, las sustancias psicoactivas y el tabaco para mantener un ambiente de trabajo seguro y sano.",
    effective: "15 de agosto de 2021",
    facts: [
      { label: "Vigencia", value: "15 de agosto de 2021" },
      { label: "Alcance", value: "Todas las instalaciones" },
    ],
    intro: [
      "DISTRIBUCIONES ALDANA & CÍA S. EN C. se compromete a mantener un ambiente de trabajo seguro y sano para sus " +
        "empleados y visitantes, a través del establecimiento de prohibiciones con alcance en todas las áreas donde se " +
        "desarrollen actividades de la organización.",
    ],
    sections: [
      {
        heading: "Prohibiciones",
        items: [
          "Sustancias Psicoactivas: Se prohíbe la posesión, uso, manufactura o distribución de sustancias psicoactivas " +
            "dentro de los predios donde la organización desarrolle sus actividades.",
          "Estado de Embriaguez: Se prohíbe presentarse al trabajo en estado de embriaguez o bajo efectos de sustancias " +
            "psicoactivas, dado que representa una falta a la presente política y genera riesgos a la seguridad personal, " +
            "de los compañeros de trabajo y comunidad en general.",
          "Consumo de Tabaco: La empresa prohíbe el consumo de tabaco al interior de las instalaciones o lugar donde se " +
            "desarrolle la labor, por el riesgo que se deriva de ello al producir daños en la salud de los trabajadores y " +
            "la exposición a riesgos de explosión e incendios.",
        ],
      },
      {
        heading: "Disposiciones",
        items: [
          "El cumplimiento de la política es responsabilidad y obligación de todo el personal de la organización.",
          "La organización se reservará el derecho de permitir el acceso de personal ajeno a la organización que incurra en " +
            "el incumplimiento de la política.",
          "La empresa establece sanciones disciplinarias a cualquier violación de esta política por parte de los empleados, " +
            "las que pudieren incluir la suspensión y/o la terminación del contrato.",
          "La empresa implementará mecanismos de control para garantizar el correcto cumplimiento de la presente política " +
            "por parte del personal y partes interesadas que deseen acceder a las instalaciones.",
        ],
      },
      { heading: "Alcance", paragraphs: [coverage] },
      signed("15 de agosto de 2021"),
    ],
  },
];

export const policyBySlug = (slug: string | undefined) => policies.find((p) => p.slug === slug);

/** Las que ve cualquiera: van en el pie, en /politicas y en el mapa del sitio. */
export const publicPolicies = policies.filter((p) => p.audience === "public");

/** Las del personal (cuenta interna). Ocultarlas no las vuelve secretas: el texto viaja con la web. */
export const staffPolicies = policies.filter((p) => p.audience === "staff");
