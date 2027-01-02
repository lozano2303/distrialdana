package co.distrialdana.security;

import java.net.InetAddress;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.AuditLog;
import co.distrialdana.security.persistence.AuditLogRepository;

/**
 * La auditoría para los demás módulos: audit_log es de security, así que nadie más escribe en su tabla. Se llama dentro
 * de la transacción del cambio, para que el cambio y su registro se guarden juntos o ninguno.
 */
@Service
public class AuditTrail {

	private final AppUserRepository users;

	private final AuditLogRepository audit;

	AuditTrail(AppUserRepository users, AuditLogRepository audit) {
		this.users = users;
		this.audit = audit;
	}

	/**
	 * @param userId quién lo hizo, o null si fue la plataforma
	 * @param module el módulo que hizo el cambio, por ejemplo {@code locations}
	 * @param action qué se hizo, por ejemplo {@code agency.update}
	 * @param oldValues y {@code newValues}: JSON con lo de antes y lo de después, o null
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(UUID userId, String module, String action, String entityName, String entityId,
			String oldValues, String newValues, InetAddress ipAddress) {
		audit.save(new AuditLog(userId == null ? null : users.getReferenceById(userId), module, action, entityName,
				entityId, oldValues, newValues, ipAddress));
	}

}
