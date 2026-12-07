/**
 * Integración con el ERP (erp_integration): importa los reportes que exporta el ERP y los traduce a los datos de cada
 * módulo. Es la capa anticorrupción: solo este módulo conoce las columnas del ERP (RNF-MAN-02). Hexagonal (ADR-018).
 */
@org.springframework.modulith.ApplicationModule(displayName = "erp_integration")
package co.distrialdana.erp;
