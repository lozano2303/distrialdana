// Datos estructurados de schema.org en JSON-LD: Google los lee para la ficha de la empresa y de cada sede.

import { agencies, company, companyNit, serviceChannels } from "./content";

function JsonLd({ data }: { data: object }) {
  // JSON.stringify no escapa "<": se cambia para que un texto nunca pueda cerrar la etiqueta <script>
  const json = JSON.stringify(data).replace(/</g, "\\u003c");
  return <script type="application/ld+json">{json}</script>;
}

const origin = () => window.location.origin;

/** La empresa, en el inicio. */
export function OrganizationData() {
  const main = agencies.find((a) => a.main) ?? agencies[0];
  return (
    <JsonLd
      data={{
        "@context": "https://schema.org",
        "@type": "Organization",
        name: company.tradeName,
        legalName: company.legalName,
        foundingDate: company.founded,
        taxID: companyNit,
        url: `${origin()}/`,
        logo: `${origin()}/icon-512.png`,
        email: serviceChannels.email,
        telephone: serviceChannels.phone,
        address: main && { "@type": "PostalAddress", streetAddress: main.address, addressCountry: "CO" },
        areaServed: ["Huila", "Caquetá", "Tolima", "Putumayo"],
      }}
    />
  );
}

/** Cada agencia, en Contacto. */
export function AgenciesData() {
  return (
    <>
      {agencies.map((agency) => (
        <JsonLd
          key={agency.id}
          data={{
            "@context": "https://schema.org",
            "@type": "WholesaleStore",
            name: `${company.tradeName} ${agency.name}`,
            parentOrganization: { "@type": "Organization", name: company.legalName },
            address: { "@type": "PostalAddress", streetAddress: agency.address, addressRegion: agency.zone, addressCountry: "CO" },
            telephone: agency.phones[0],
            url: `${origin()}/contacto`,
            openingHours: ["Mo-Fr 08:00-18:00", "Sa 08:00-12:00"],
          }}
        />
      ))}
    </>
  );
}
