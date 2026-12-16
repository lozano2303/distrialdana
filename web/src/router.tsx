import type { ReactNode } from "react";
import { createBrowserRouter, Navigate, useLocation } from "react-router";

import { AccountPage } from "./account/AccountPage";
import { ProfileSection } from "./account/ProfileSection";
import { SecuritySection } from "./account/SecuritySection";
import { Layout } from "./layout/Layout";
import { CartPage } from "./cart/CartPage";
import { OrderPage } from "./quotes/OrderPage";
import { QuotePage } from "./quotes/QuotePage";
import { QuotesPage } from "./quotes/QuotesPage";
import { CatalogPage } from "./catalog/CatalogPage";
import { PartnerPage } from "./catalog/PartnerPage";
import { ProductPage } from "./catalog/ProductPage";
import { SearchPage } from "./catalog/SearchPage";
import { ActivatePage } from "./pages/ActivatePage";
import { HomePage, NotFoundPage } from "./pages/HomePage";
import { LoginPage } from "./pages/LoginPage";
import { RecoverPage } from "./pages/RecoverPage";
import { RegisterPage } from "./pages/RegisterPage";
import { MyBusinessPage } from "./customers/MyBusinessPage";
import {
  canEditLocations,
  canExportErpChanges,
  canImportErpReports,
  canReviewRegistrations,
  canSeeCustomers,
  canSeeLocations,
  canSeeQuotes,
  canUsePanel,
  hasAnyRole,
  isCustomer,
} from "./panel/access";
import { BusinessChangeReviewPage } from "./panel/customers/BusinessChangeReviewPage";
import { BusinessChangesPage } from "./panel/customers/BusinessChangesPage";
import { CustomerPage } from "./panel/customers/CustomerPage";
import { CustomersPage } from "./panel/customers/CustomersPage";
import { ErpChangesPage } from "./panel/customers/ErpChangesPage";
import { ImportPage } from "./panel/erp/ImportPage";
import { ImportsPage } from "./panel/erp/ImportsPage";
import { RegistrationReviewPage } from "./panel/customers/RegistrationReviewPage";
import { RegistrationsPage } from "./panel/customers/RegistrationsPage";
import { AuditPage } from "./panel/audit/AuditPage";
import { ClassificationPage } from "./panel/catalog/ClassificationPage";
import { NewProductPage } from "./panel/catalog/NewProductPage";
import { PartnersPage } from "./panel/catalog/PartnersPage";
import { ProductAdminPage } from "./panel/catalog/ProductAdminPage";
import { ProductsPage } from "./panel/catalog/ProductsPage";
import { AgencyPage, NewAgencyPage } from "./panel/locations/AgencyPage";
import { LocationsPage } from "./panel/locations/LocationsPage";
import { PanelHome, PanelLayout } from "./panel/PanelLayout";
import { DeskPage } from "./panel/quotes/DeskPage";
import { DeskQuotePage } from "./panel/quotes/DeskQuotePage";
import { RequireRole } from "./panel/RequireRole";
import { UserDetailPage } from "./panel/users/UserDetailPage";
import { UsersPage } from "./panel/users/UsersPage";
import { RequireSession } from "./session/RequireSession";
import { useSession, type Me } from "./session/SessionProvider";
import { AboutPage } from "./site/AboutPage";
import { ContactPage } from "./site/ContactPage";
import { LegalNoticePage } from "./site/LegalNoticePage";
import { PoliciesPage, PolicyPage } from "./site/PoliciesPage";

/**
 * Las pantallas de entrada no tienen sentido con la sesión abierta: llevan siempre al inicio, también al ingresar
 * (12-ux-ui/navigation-map.md). Antes volvían a la página anterior y esa memoria dejaba a la persona en el formulario.
 */
function AnonymousOnly({ children }: { children: ReactNode }) {
  const { session } = useSession();
  const location = useLocation();
  const state = location.state as { signingOut?: boolean } | null;
  return session.status === "authenticated" && !state?.signingOut ? <Navigate to="/" replace /> : children;
}

const admin = (me: Me) => hasAnyRole(me, ["admin"]);

// Las rutas de 12-ux-ui/navigation-map.md que ya tienen pantalla
export const routes = [
  {
    element: <Layout />,
    children: [
      { index: true, element: <HomePage /> },
      { path: "catalogo", element: <CatalogPage /> },
      { path: "catalogo/:line", element: <CatalogPage /> },
      { path: "aliados/:partnerId", element: <PartnerPage /> },
      { path: "producto/:slug", element: <ProductPage /> },
      { path: "buscar", element: <SearchPage /> },
      { path: "nosotros", element: <AboutPage /> },
      { path: "contacto", element: <ContactPage /> },
      { path: "politicas", element: <PoliciesPage /> },
      { path: "politicas/:slug", element: <PolicyPage /> },
      { path: "aviso-legal", element: <LegalNoticePage /> },
      { path: "ingresar", element: <AnonymousOnly><LoginPage /></AnonymousOnly> },
      { path: "registro", element: <AnonymousOnly><RegisterPage /></AnonymousOnly> },
      { path: "activar", element: <AnonymousOnly><ActivatePage /></AnonymousOnly> },
      { path: "recuperar", element: <AnonymousOnly><RecoverPage /></AnonymousOnly> },
      { path: "carrito", element: <RequireSession><RequireRole allow={isCustomer}><CartPage /></RequireRole></RequireSession> },
      { path: "cotizaciones", element: <RequireSession><RequireRole allow={isCustomer}><QuotesPage /></RequireRole></RequireSession> },
      { path: "cotizaciones/:quoteId", element: <RequireSession><RequireRole allow={isCustomer}><QuotePage /></RequireRole></RequireSession> },
      { path: "pedidos/:orderId", element: <RequireSession><RequireRole allow={isCustomer}><OrderPage /></RequireRole></RequireSession> },
      // Mi cuenta y Mi negocio comparten el marco con el menú lateral (12-ux-ui/navigation-map.md)
      {
        element: <RequireSession><AccountPage /></RequireSession>,
        children: [
          { path: "mi-negocio", element: <RequireRole allow={isCustomer}><MyBusinessPage /></RequireRole> },
          {
            path: "cuenta",
            children: [
              { index: true, element: <Navigate to="datos" replace /> },
              { path: "datos", element: <ProfileSection /> },
              // También el enlace de los avisos de seguridad (SecurityNotices)
              { path: "seguridad", element: <SecuritySection /> },
              // Las rutas de antes, por si alguien las guardó
              { path: "contrasena", element: <Navigate to="/cuenta/seguridad" replace /> },
              { path: "correo", element: <Navigate to="/cuenta/seguridad" replace /> },
              { path: "sesiones", element: <Navigate to="/cuenta/seguridad" replace /> },
            ],
          },
        ],
      },
      {
        path: "panel",
        element: <RequireSession><RequireRole allow={canUsePanel}><PanelLayout /></RequireRole></RequireSession>,
        children: [
          { index: true, element: <PanelHome /> },
          { path: "cotizaciones", element: <RequireRole allow={canSeeQuotes}><DeskPage /></RequireRole> },
          { path: "cotizaciones/:quoteId", element: <RequireRole allow={canSeeQuotes}><DeskQuotePage /></RequireRole> },
          { path: "ubicaciones", element: <RequireRole allow={canSeeLocations}><LocationsPage /></RequireRole> },
          { path: "ubicaciones/nueva", element: <RequireRole allow={canEditLocations}><NewAgencyPage /></RequireRole> },
          { path: "ubicaciones/:agencyId", element: <RequireRole allow={canSeeLocations}><AgencyPage /></RequireRole> },
          { path: "clientes", element: <RequireRole allow={canSeeCustomers}><CustomersPage /></RequireRole> },
          { path: "clientes/registros", element: <RequireRole allow={canReviewRegistrations}><RegistrationsPage /></RequireRole> },
          { path: "clientes/registros/cambios", element: <RequireRole allow={canReviewRegistrations}><BusinessChangesPage /></RequireRole> },
          { path: "clientes/registros/cambios/:changeId", element: <RequireRole allow={canReviewRegistrations}><BusinessChangeReviewPage /></RequireRole> },
          { path: "clientes/registros/:registrationId", element: <RequireRole allow={canReviewRegistrations}><RegistrationReviewPage /></RequireRole> },
          { path: "clientes/cambios-erp", element: <RequireRole allow={canExportErpChanges}><ErpChangesPage /></RequireRole> },
          { path: "clientes/:customerId", element: <RequireRole allow={canSeeCustomers}><CustomerPage /></RequireRole> },
          { path: "erp/importaciones", element: <RequireRole allow={canImportErpReports}><ImportsPage /></RequireRole> },
          { path: "erp/importaciones/:importId", element: <RequireRole allow={canImportErpReports}><ImportPage /></RequireRole> },
          { path: "usuarios", element: <RequireRole allow={admin}><UsersPage /></RequireRole> },
          { path: "usuarios/:userId", element: <RequireRole allow={admin}><UserDetailPage /></RequireRole> },
          { path: "catalogo", element: <RequireRole allow={admin}><ProductsPage /></RequireRole> },
          { path: "catalogo/aliados", element: <RequireRole allow={admin}><PartnersPage /></RequireRole> },
          { path: "catalogo/clasificacion", element: <RequireRole allow={admin}><ClassificationPage /></RequireRole> },
          { path: "catalogo/productos/nuevo", element: <RequireRole allow={admin}><NewProductPage /></RequireRole> },
          { path: "catalogo/productos/:productId", element: <RequireRole allow={admin}><ProductAdminPage /></RequireRole> },
          { path: "auditoria", element: <RequireRole allow={admin}><AuditPage /></RequireRole> },
          { path: "*", element: <NotFoundPage /> },
        ],
      },
      { path: "*", element: <NotFoundPage /> },
    ],
  },
];

export const router = createBrowserRouter(routes);
