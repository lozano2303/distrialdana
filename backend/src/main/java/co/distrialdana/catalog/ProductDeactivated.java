package co.distrialdana.catalog;

import java.util.UUID;

/**
 * El administrador desactivó un producto: deja de salir en todos los catálogos (02-domain/domain-events.md). Lo
 * escuchará Cotizaciones para avisar si estaba en un carrito (por confirmar qué se hace con él).
 *
 * @param deactivatedBy el administrador que lo desactivó
 */
public record ProductDeactivated(UUID productId, UUID deactivatedBy) {
}
