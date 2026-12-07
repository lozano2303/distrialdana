-- Los reportes del ERP son Excel (.xlsx): Q-035 y ADR-020. Ningún otro tipo entra en erp_report.

INSERT INTO storage.file_category_media_type (file_category_id, media_type)
SELECT file_category_id, 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
FROM storage.file_category
WHERE code = 'erp_report';
