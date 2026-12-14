-- 4.000 clientes ficticios para la carga del carrito (distrialdana-docs, 11-quality/performance-testing.md#carga-del-carrito):
-- cada uno con su cuenta, su sesión abierta, su negocio aprobado y una sucursal. Los 1.000 primeros son de la agencia 1
-- (la última caja y el stock en vivo); los demás se reparten entre las cuatro. customers.js arma sus tokens con estos ids.
-- No tienen contraseña: nadie puede entrar con ellos. Solo se cargan en la base de la prueba.

SELECT count(*) > 0 AS ya_cargado FROM customers.customer WHERE erp_code LIKE 'PRB-%' \gset
\if :ya_cargado
  -- Las sesiones duran 30 días: se renuevan para que la prueba sirva otro día
  UPDATE security.auth_session SET created_at = now(), expires_at = now() + interval '30 days'
  WHERE jti::text LIKE 'c1000000-0000-7000-8000-%';
  \echo 'Los clientes de carga ya estaban cargados'
  \quit
\endif

BEGIN;

CREATE TEMP TABLE lt_customer AS
SELECT n,
  ('c0000000-0000-7000-8000-' || lpad(to_hex(n), 12, '0'))::uuid AS user_id,
  ('c1000000-0000-7000-8000-' || lpad(to_hex(n), 12, '0'))::uuid AS jti,
  uuidv7() AS customer_id,
  uuidv7() AS registration_id,
  CASE WHEN n <= 1000 THEN 1 ELSE (n - 1) % 4 + 1 END AS agency_id
FROM generate_series(1, 4000) n;

INSERT INTO security.app_user (app_user_id, user_status_id, user_type, email, email_verified_at)
SELECT user_id, (SELECT user_status_id FROM security.user_status WHERE code = 'active'), 'customer',
  'carga-' || n || '@example.com', now()
FROM lt_customer;

INSERT INTO security.auth_session (app_user_id, jti, created_at, expires_at)
SELECT user_id, jti, now(), now() + interval '30 days' FROM lt_customer;

INSERT INTO customers.customer (customer_id, erp_code, business_name, agency_id)
SELECT customer_id, 'PRB-' || n, 'Tienda Ficticia ' || n, agency_id FROM lt_customer;

INSERT INTO customers.business_registration (business_registration_id, app_user_id, document_type, tax_id, legal_name,
  business_name, phone, email, status, reviewed_by, reviewed_at)
SELECT registration_id, user_id, 'NIT', (700000000 + n) || '-1', 'Tienda Ficticia ' || n, 'Tienda Ficticia ' || n,
  '3000000000', 'carga-' || n || '@example.com', 'approved', user_id, now()
FROM lt_customer;

INSERT INTO customers.business_registration_branch (business_registration_id, address, municipality_id, customer_id)
SELECT registration_id, 'Calle ' || n,
  (SELECT municipality_id FROM locations.agency a WHERE a.agency_id = lt.agency_id), customer_id
FROM lt_customer lt;

-- La última caja (K6-06): 10 cajas en la agencia 1. Y las que se miran en vivo (K6-07): 50 presentaciones con de sobra
INSERT INTO catalog.product (brand_id, segment_id, commercial_name, slug)
SELECT (SELECT min(brand_id) FROM catalog.brand WHERE name LIKE 'Sello %'),
  (SELECT min(segment_id) FROM catalog.segment WHERE name LIKE 'Subgrupo %'), x.name, x.slug
FROM (VALUES ('Referencia escasa', 'ultima-caja'), ('Referencia vigilada', 'stock-en-vivo')) AS x(name, slug);

INSERT INTO catalog.presentation (product_id, reference, short_name, packaging, units_per_box, sort_order)
SELECT product_id, 'PRB-ULTIMA', 'REFERENCIA ESCASA', 'Empaque', 12, 1 FROM catalog.product WHERE slug = 'ultima-caja'
UNION ALL
SELECT product_id, 'PRB-VIVO-' || g, 'REFERENCIA VIGILADA ' || g, 'Empaque', 12, g
FROM catalog.product, generate_series(1, 50) g WHERE slug = 'stock-en-vivo';

INSERT INTO catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock, synced_at)
SELECT presentation_id, 1, CASE WHEN reference = 'PRB-ULTIMA' THEN 10 ELSE 1000 END, now()
FROM catalog.presentation WHERE reference = 'PRB-ULTIMA' OR reference LIKE 'PRB-VIVO-%';

COMMIT;

ANALYZE security.app_user, security.auth_session, customers.customer, customers.business_registration,
  customers.business_registration_branch, catalog.product, catalog.presentation, catalog.presentation_stock;

SELECT (SELECT count(*) FROM customers.customer WHERE erp_code LIKE 'PRB-%') AS clientes;
