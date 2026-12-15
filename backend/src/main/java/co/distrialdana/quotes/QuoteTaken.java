package co.distrialdana.quotes;

import java.util.UUID;

/** Un asesor tomó la solicitud (HU-QUO-003). No genera avisos: a los demás les desaparece de pendientes. */
public record QuoteTaken(UUID eventId, UUID quoteId, String quoteNumber, int agencyId, UUID advisorId) {
}
