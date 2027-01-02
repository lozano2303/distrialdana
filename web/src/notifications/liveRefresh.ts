import type { QueryClient, QueryKey } from "@tanstack/react-query";

/**
 * Lo que hay que volver a pedir cuando llega un aviso en vivo, según su tipo. El aviso solo trae el texto de la
 * campana; los datos de la pantalla se vuelven a leer por REST para no mostrar algo viejo.
 */
const STALE: Record<string, QueryKey[]> = {
  // El cliente: su negocio cambió de estado, y con él si el carrito puede apartar cajas
  business_registration_approved: [["customers", "my-registration"], ["quotes", "cart"]],
  business_registration_rejected: [["customers", "my-registration"], ["quotes", "cart"]],
  business_branch_disabled: [["customers", "my-registration"], ["quotes", "cart"]],
  business_branch_enabled: [["customers", "my-registration"], ["quotes", "cart"]],
  business_change_approved: [["customers", "my-registration"], ["quotes", "cart"]],
  business_change_rejected: [["customers", "my-registration"]],
  // Le levantaron la suspensión de las reservas (HU-CUS-003)
  customer_reservations_restored: [["customers", "my-registration"], ["quotes", "cart"]],
  // El personal: hay un registro nuevo o que cambió de bandeja
  business_registration_submitted: [["customers", "registrations"], ["customers", "registration"]],
  quick_review_requested: [["customers", "registrations"], ["customers", "registration"]],
  new_customer_sent_to_credit: [["customers", "registrations"], ["customers", "registration"], ["customers", "erp-changes"]],
  business_change_submitted: [["customers", "business-changes"], ["customers", "business-change"]],
  business_change_sent_to_credit: [["customers", "business-changes"], ["customers", "business-change"]],
  customer_reservations_suspended: [["customers", "customer"], ["customers", "incidents"], ["customers", "suspensions"]],
  erp_import_failed: [["erp"]],
  // Las cotizaciones: la solicitud nueva o que volvió y la que canceló el cliente, al asesor; los precios, al cliente
  quote_requested: [["quotes", "desk"]],
  quote_cancelled: [["quotes", "desk"]],
  quote_priced: [["quotes", "quotes"]],
  // La canceló el asesor: también libera el límite de abiertas del carrito
  quote_cancelled_by_advisor: [["quotes", "quotes"], ["quotes", "cart"]],
  // Los roles también cambian el menú: la sesión se renueva aparte (ver rolesChanged)
  roles_changed: [["account", "me"]],
};

/** Los roles van en el token: si cambian, hay que pedir uno nuevo antes de volver a leer la cuenta. */
export function rolesChanged(type: string): boolean {
  return type === "roles_changed";
}

export function refreshFor(queryClient: QueryClient, type: string): void {
  for (const queryKey of STALE[type] ?? []) {
    void queryClient.invalidateQueries({ queryKey });
  }
}
