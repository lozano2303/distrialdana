-- Categorías de archivo con sus tipos, tamaños (TD-013) y plazos de retención (02-storage.dbml, ADR-011).
-- erp_report todavía no acepta ningún tipo: depende de lo que exporte el ERP (Q-035).

INSERT INTO storage.file_category
  (code, name, owner_module, is_public, max_size_bytes, purge_after_upload_days, purge_after_replaced_days) VALUES
  ('catalog_image',           'Imagen del catálogo',      'catalog',          true,   2097152, NULL, 45),
  ('purchase_order_document', 'PDF de orden de compra',   'purchasing',       false,  5242880, NULL, NULL),
  ('resume',                  'Hoja de vida',             'customer_service', false,  5242880, 90,   NULL),
  ('pqrsf_attachment',        'Soporte de PQRSF',         'customer_service', false,  5242880, 90,   NULL),
  ('erp_report',              'Reporte del ERP',          'erp_integration',  false, 20971520, 90,   NULL);

INSERT INTO storage.file_category_media_type (file_category_id, media_type)
SELECT c.file_category_id, t.media_type
FROM (VALUES
  ('catalog_image',           'image/webp'),
  ('purchase_order_document', 'application/pdf'),
  ('resume',                  'application/pdf'),
  ('pqrsf_attachment',        'application/pdf'),
  ('pqrsf_attachment',        'image/jpeg'),
  ('pqrsf_attachment',        'image/png')
) AS t (code, media_type)
JOIN storage.file_category c ON c.code = t.code;
