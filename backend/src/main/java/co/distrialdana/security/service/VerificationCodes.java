package co.distrialdana.security.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.VerificationCode;
import co.distrialdana.security.persistence.VerificationCodeRepository;
import co.distrialdana.security.persistence.VerificationPurpose;

/**
 * Los códigos de 6 dígitos que llegan por correo (security-rules.md): solo se guarda su hash, vencen a los 15
 * minutos, aceptan 5 intentos, sirven una sola vez y solo vale el último emitido de cada propósito.
 */
@Component
class VerificationCodes {

	static final Duration VALIDITY = Duration.ofMinutes(15);

	private static final int CODE_BOUND = 1_000_000;

	private final SecureRandom random = new SecureRandom();

	private final VerificationCodeRepository codes;

	private final PasswordEncoder passwordEncoder;

	/** Contra qué comparar cuando no hay código: así la respuesta tarda lo mismo que con uno equivocado. */
	private final String dummyHash;

	VerificationCodes(VerificationCodeRepository codes, PasswordEncoder passwordEncoder) {
		this.codes = codes;
		this.passwordEncoder = passwordEncoder;
		this.dummyHash = passwordEncoder.encode(newCode());
	}

	/** Emite un código nuevo e invalida los anteriores del mismo propósito. Devuelve el código para el correo. */
	String issue(AppUser user, VerificationPurpose purpose, Instant now, RequestOrigin origin) {
		return issue(user, purpose, null, now, origin);
	}

	/** Igual, con el correo al que va el código cuando no es el de la cuenta (cambio de correo). */
	String issue(AppUser user, VerificationPurpose purpose, String targetEmail, Instant now, RequestOrigin origin) {
		for (VerificationCode previous : codes.findByAppUserAndPurposeAndUsedAtIsNull(user, purpose)) {
			previous.expire(now);
		}
		String code = newCode();
		codes.save(new VerificationCode(user, purpose, passwordEncoder.encode(code), targetEmail, now.plus(VALIDITY),
				origin.ipAddress()));
		return code;
	}

	/**
	 * Hace el mismo cálculo que {@link #issue} sin emitir nada. Lo usa quien responde igual aunque no haya a quién
	 * mandarle un código: sin esto, el tiempo de respuesta delata qué correos tienen cuenta (hallazgo S-02).
	 */
	void pretendToIssue() {
		passwordEncoder.encode(newCode());
	}

	/**
	 * Gasta el código si es correcto y lo devuelve, por si trae el correo de destino. Si no, suma un intento y lanza
	 * invalid_code: quien llama no debe deshacer la transacción, para que el intento quede guardado.
	 */
	VerificationCode consume(AppUser user, VerificationPurpose purpose, String code, Instant now) {
		VerificationCode stored = check(user, purpose, code, now);
		stored.markUsed(now);
		return stored;
	}

	/** Como {@link #consume}, pero sin gastarlo: quien llama lo marca como usado cuando termina sus revisiones. */
	VerificationCode check(AppUser user, VerificationPurpose purpose, String code, Instant now) {
		VerificationCode stored = codes.findFirstByAppUserAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(user, purpose)
			.filter(found -> found.isUsable(now))
			.orElseThrow(() -> rejectWithoutCode(code));
		if (!passwordEncoder.matches(code, stored.getCodeHash())) {
			stored.registerFailedAttempt();
			throw invalidCode();
		}
		return stored;
	}

	/** El error cuando no hay cuenta o no hay código vigente, después del mismo cálculo que con un código equivocado. */
	ApiException rejectWithoutCode(String code) {
		passwordEncoder.matches(code, dummyHash);
		return invalidCode();
	}

	private String newCode() {
		return "%06d".formatted(random.nextInt(CODE_BOUND));
	}

	private static ApiException invalidCode() {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_code", "El código no sirve",
				"El código no es válido o ya venció. Pide uno nuevo.");
	}

}
