import { Link } from "react-router";

import { ProductForm } from "./ProductForm";

/** Crear un producto: nace activo pero no sale en el catálogo hasta que tenga una presentación activa. */
export function NewProductPage() {
  return (
    <>
      <p>
        <Link to="/panel/catalogo">← Volver al catálogo</Link>
      </p>
      <h1>Nuevo producto</h1>
      <ProductForm />
    </>
  );
}
