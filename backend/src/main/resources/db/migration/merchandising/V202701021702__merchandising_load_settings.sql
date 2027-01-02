-- Con qué arranca la configuración (Q-074, por confirmar). El administrador la cambia en la plataforma.
INSERT INTO merchandising.merchandising_setting (cycle_reference_monday, holiday_policy) VALUES ('2026-01-05', 'move');

INSERT INTO merchandising.workday (day_of_week, starts_at, ends_at, target_visit_minutes)
SELECT day, '07:30', '16:30', 420 FROM generate_series(1, 6) AS day;
