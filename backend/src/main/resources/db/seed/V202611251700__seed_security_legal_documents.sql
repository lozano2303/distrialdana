-- Semilla de local y QA: una versión ficticia de cada documento legal, para poder registrarse.
-- Los textos reales los publica la empresa y se cargan desde el panel de administración, nunca desde aquí.
INSERT INTO security.legal_document (document_type, version, title, content_url, effective_from) VALUES
  ('privacy_policy',          '0.1-local', 'Política de tratamiento de datos (ficticia)',     'https://example.com/legal/politica-de-datos',   '2026-01-01T00:00:00Z'),
  ('data_processing_consent', '0.1-local', 'Autorización de tratamiento de datos (ficticia)', 'https://example.com/legal/autorizacion-datos',  '2026-01-01T00:00:00Z'),
  ('terms_of_service',        '0.1-local', 'Términos y condiciones (ficticios)',              'https://example.com/legal/terminos',            '2026-01-01T00:00:00Z');
