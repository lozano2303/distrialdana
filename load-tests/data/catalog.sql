-- Catálogo ficticio para la prueba de carga: unas 2.500 presentaciones, el volumen de los supuestos
-- (distrialdana-docs, 11-quality/performance-testing.md#supuestos-de-uso). Se suma a la semilla de local.
-- Ningún nombre, marca ni referencia es de la empresa. Solo se carga en la base de la prueba (infra/compose.loadtest.yaml).
-- Trae tildes (para la búsqueda), productos sin nombre comercial y presentaciones agotadas (cerca del 8 %).
-- Los nombres de relleno (Grupo, Subgrupo, Aliado Ficticio, Sello, PRB-) no empiezan como ninguna palabra que busca k6:
-- así la búsqueda de dos letras no encuentra todo el catálogo, como tampoco pasaría con los datos reales.

SELECT count(*) > 100 AS ya_cargado FROM catalog.presentation \gset
\if :ya_cargado
  \echo 'El catálogo de carga ya estaba cargado'
  \quit
\endif

BEGIN;

-- Cuatro categorías más por línea, cada una con cuatro segmentos
INSERT INTO catalog.category (product_line_id, name, sort_order)
SELECT l.product_line_id, 'Grupo ' || l.sort_order || '.' || g, 10 + g
FROM catalog.product_line l, generate_series(1, 4) g;

INSERT INTO catalog.segment (category_id, name, sort_order)
SELECT c.category_id, 'Subgrupo ' || c.category_id || '.' || g, g
FROM catalog.category c, generate_series(1, 4) g
WHERE c.name LIKE 'Grupo %';

-- 36 aliados más (40 en total), repartidos en las tres líneas, con tres marcas cada uno
INSERT INTO catalog.partner (product_line_id, code, name, sort_order)
SELECT l.product_line_id, 'PRB-' || lpad(g::text, 3, '0'), 'Aliado Ficticio ' || g, 10 + g
FROM generate_series(1, 36) g
JOIN catalog.product_line l ON l.sort_order = g % 3 + 1;

INSERT INTO catalog.brand (partner_id, name)
SELECT p.partner_id, 'Sello ' || p.partner_id || '.' || g
FROM catalog.partner p, generate_series(1, 3) g
WHERE p.code LIKE 'PRB-%';

CREATE TEMP TABLE lt_brand AS
SELECT b.brand_id, p.product_line_id,
  row_number() OVER (PARTITION BY p.product_line_id ORDER BY b.brand_id) AS n,
  count(*) OVER (PARTITION BY p.product_line_id) AS total
FROM catalog.brand b JOIN catalog.partner p USING (partner_id);

CREATE TEMP TABLE lt_segment AS
SELECT s.segment_id, c.product_line_id,
  row_number() OVER (PARTITION BY c.product_line_id ORDER BY s.segment_id) AS n,
  count(*) OVER (PARTITION BY c.product_line_id) AS total
FROM catalog.segment s JOIN catalog.category c USING (category_id);

CREATE TEMP TABLE lt_word AS
SELECT l.product_line_id, w.word,
  row_number() OVER (PARTITION BY l.product_line_id ORDER BY w.word) AS n,
  count(*) OVER (PARTITION BY l.product_line_id) AS total
FROM (VALUES
  ('confectionery', 'Galletas'), ('confectionery', 'Chocolatina'), ('confectionery', 'Caramelos'),
  ('confectionery', 'Bombón'), ('confectionery', 'Gomitas'), ('confectionery', 'Wafer'),
  ('confectionery', 'Turrón'), ('confectionery', 'Masmelos'),
  ('food', 'Arroz'), ('food', 'Pasta'), ('food', 'Atún'), ('food', 'Lentejas'), ('food', 'Fríjol'),
  ('food', 'Aceite'), ('food', 'Café'), ('food', 'Panela'), ('food', 'Jugo'), ('food', 'Avena'),
  ('cleaning', 'Jabón'), ('cleaning', 'Detergente'), ('cleaning', 'Lavaplatos'), ('cleaning', 'Suavizante'),
  ('cleaning', 'Blanqueador'), ('cleaning', 'Champú'), ('cleaning', 'Crema dental'), ('cleaning', 'Desinfectante')
) AS w(line, word)
JOIN catalog.product_line l ON l.code = w.line;

CREATE TEMP TABLE lt_flavor AS
SELECT f.flavor, row_number() OVER (ORDER BY f.flavor) AS n, count(*) OVER () AS total
FROM (VALUES ('limón'), ('maracuyá'), ('café'), ('maní'), ('fresa'), ('piña'), ('coco'), ('arequipe'),
  ('vainilla'), ('mora'), ('lulo'), ('guanábana'), ('menta'), ('miel'), ('canela'), ('azúcar'),
  ('naranja'), ('mandarina'), ('uva'), ('almendras'), ('integral'), ('pétalos')) AS f(flavor);

-- 1.000 productos. Uno de cada veinte sin nombre comercial: muestra el de su primera presentación (Q-033)
INSERT INTO catalog.product (brand_id, segment_id, commercial_name, slug)
SELECT b.brand_id, s.segment_id,
  CASE WHEN g % 20 = 0 THEN NULL ELSE w.word || ' de ' || f.flavor || ' ' || g END,
  'carga-' || g
FROM generate_series(1, 1000) g
JOIN catalog.product_line l ON l.sort_order = g % 3 + 1
JOIN lt_brand b ON b.product_line_id = l.product_line_id AND b.n = (g / 3) % b.total + 1
JOIN lt_segment s ON s.product_line_id = l.product_line_id AND s.n = (g / 7) % s.total + 1
JOIN lt_word w ON w.product_line_id = l.product_line_id AND w.n = (g / 3) % w.total + 1
JOIN lt_flavor f ON f.n = (g / 11) % f.total + 1;

-- Dos o tres presentaciones por producto: 2.500 en total
INSERT INTO catalog.presentation (product_id, reference, short_name, packaging, units_per_box, sort_order)
SELECT p.product_id,
  'PRB-' || lpad((num.n * 10 + gs.k)::text, 6, '0'),
  upper(coalesce(p.commercial_name, 'Producto ' || num.n)) || ' ' || sz.size,
  'Empaque de ' || sz.size, 12 * gs.k, gs.k
FROM catalog.product p
CROSS JOIN LATERAL (SELECT substring(p.slug FROM 7)::int AS n) num
CROSS JOIN LATERAL generate_series(1, num.n % 2 + 2) AS gs(k)
JOIN (VALUES (1, '250G'), (2, '500G'), (3, '1000G')) AS sz(k, size) ON sz.k = gs.k
WHERE p.slug LIKE 'carga-%';

-- La semilla trae dos agencias: con estas quedan las cuatro de los supuestos
INSERT INTO locations.agency (name, municipality_id)
SELECT 'Agencia Ficticia ' || g, (SELECT min(municipality_id) FROM locations.municipality) + g
FROM generate_series((SELECT count(*) + 1 FROM locations.agency), 4) g;

-- Cada agencia tiene su propio stock; las agotadas lo están en todas, para que sigan siendo cerca del 8 %
INSERT INTO catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock, synced_at)
SELECT p.presentation_id, a.agency_id,
  CASE WHEN abs(hashtext(p.reference)) % 100 < 8 THEN 0
       ELSE 5 + abs(hashtext(p.reference || '/' || a.agency_id)) % 200 END,
  now()
FROM catalog.presentation p
CROSS JOIN locations.agency a
WHERE p.reference LIKE 'PRB-%';

COMMIT;

ANALYZE catalog.category, catalog.segment, catalog.partner, catalog.brand, catalog.product,
  catalog.presentation, catalog.presentation_stock;

SELECT (SELECT count(*) FROM catalog.partner) AS aliados,
  (SELECT count(*) FROM catalog.product) AS productos,
  (SELECT count(*) FROM catalog.presentation) AS presentaciones,
  (SELECT count(*) FROM catalog.presentation_stock WHERE boxes_in_stock = 0) AS agotadas;
