-- El aviso de Integración con el ERP (HU-ERP-001): a quien subió un reporte que se rechazó o no se pudo cargar.

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('erp_import_failed', 'Importación del ERP sin cargar', 'Un reporte del ERP se rechazó o no se pudo cargar', 'ErpImportFailed');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, 'in_app', 'Importación sin cargar',
       'El reporte {{fileName}} no se cargó: {{reason}}'
FROM notifications.notification_type t
WHERE t.code = 'erp_import_failed';
