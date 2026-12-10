package co.distrialdana.catalog.service;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import co.distrialdana.catalog.service.CatalogViews.LineShowcase;
import co.distrialdana.catalog.service.CatalogViews.LineView;
import co.distrialdana.catalog.service.CatalogViews.PartnerView;

/**
 * Las líneas y los aliados que ve el público, guardados en la memoria del proceso api: casi nunca cambian y cada
 * visita los pide (distrialdana-docs, 11-quality/performance-testing.md). Hay una sola copia de la API, así que basta
 * con vaciarla en cada cambio del panel. Lo que cambie por fuera del panel (el ERP, una semilla) se ve al vencer la
 * entrada, a más tardar en {@code distrialdana.catalog.cache-ttl}. Con {@code 0s} no guarda nada.
 */
@Component
class PublicCatalogCache {

	/** La llave de cada lista: líneas de un aliado o de todos, aliados de una línea o de todas. */
	private record Key(String list, Object filter) {
	}

	private final Cache<Key, List<?>> entries;

	/**
	 * Las imágenes de las líneas: una entrada por día, que dura un día (12-ux-ui/catalog-redesign.md). Con la caché
	 * apagada tampoco se guardan.
	 */
	private final Cache<String, List<LineShowcase>> showcase;

	PublicCatalogCache(@Value("${distrialdana.catalog.cache-ttl:60s}") Duration ttl) {
		this.entries = Caffeine.newBuilder().expireAfterWrite(ttl).maximumSize(ttl.isZero() ? 0 : 500).build();
		this.showcase = Caffeine.newBuilder()
			.expireAfterWrite(Duration.ofDays(1))
			.maximumSize(ttl.isZero() ? 0 : 2)
			.build();
	}

	List<LineShowcase> showcase(String day, Supplier<List<LineShowcase>> load) {
		return showcase.get(day, key -> load.get());
	}

	@SuppressWarnings("unchecked")
	List<LineView> lines(Long partnerId, Supplier<List<LineView>> load) {
		return (List<LineView>) entries.get(new Key("lines", partnerId), key -> load.get());
	}

	@SuppressWarnings("unchecked")
	List<PartnerView> partners(Integer lineId, Supplier<List<PartnerView>> load) {
		return (List<PartnerView>) entries.get(new Key("partners", lineId), key -> load.get());
	}

	/**
	 * Vacía todo ya y otra vez al confirmar la transacción del cambio: si alguien leyó en el medio, se habría guardado
	 * lo de antes.
	 */
	void invalidate() {
		entries.invalidateAll();
		showcase.invalidateAll();
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCompletion(int status) {
					entries.invalidateAll();
					showcase.invalidateAll();
				}
			});
		}
	}

}
