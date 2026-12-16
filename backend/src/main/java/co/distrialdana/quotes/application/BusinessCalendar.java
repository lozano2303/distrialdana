package co.distrialdana.quotes.application;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.WorkingHours;

/** El horario laboral con que se cuentan los plazos (12-ux-ui/quote-deadlines.md#el-horario-laboral). */
@SecondaryPort
public interface BusinessCalendar {

	/** El de la agencia, o el de todas si no tiene uno propio, sin festivos ni días de cierre. */
	WorkingHours of(int agencyId);

}
