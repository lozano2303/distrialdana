package co.distrialdana.merchandising.domain;

/** Los bloques con que se arma un día. */
public enum RouteItemType {

	VISIT, TASK, LUNCH, BREAK;

	/** Las visitas y las tareas cuentan para la meta de horas; el almuerzo y las pausas, no. */
	public boolean isVisitTime() {
		return this == VISIT || this == TASK;
	}

}
