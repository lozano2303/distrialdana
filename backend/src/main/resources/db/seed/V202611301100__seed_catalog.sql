-- Semilla de local y QA: un catálogo ficticio para ver y probar el catálogo público (HU-CAT-001 a 003).
-- Ningún nombre, marca ni referencia es de la empresa. El catálogo real llega del ERP o del panel, nunca desde aquí.
-- Trae tildes a propósito (para probar la búsqueda) y presentaciones agotadas (para probar soldOut).

INSERT INTO catalog.category (product_line_id, name, sort_order)
SELECT l.product_line_id, c.name, c.sort_order
FROM (VALUES
  ('confectionery', 'Galletería', 1),
  ('confectionery', 'Dulces y chocolatería', 2),
  ('food', 'Granos y pastas', 1),
  ('food', 'Bebidas', 2),
  ('cleaning', 'Limpieza del hogar', 1),
  ('cleaning', 'Cuidado personal', 2)
) AS c(line, name, sort_order)
JOIN catalog.product_line l ON l.code = c.line;

INSERT INTO catalog.segment (category_id, name, sort_order)
SELECT c.category_id, s.name, s.sort_order
FROM (VALUES
  ('Galletería', 'Galletas dulces', 1),
  ('Galletería', 'Galletas saladas', 2),
  ('Dulces y chocolatería', 'Chocolates', 1),
  ('Dulces y chocolatería', 'Caramelos', 2),
  ('Granos y pastas', 'Arroz', 1),
  ('Granos y pastas', 'Pastas', 2),
  ('Bebidas', 'Jugos', 1),
  ('Limpieza del hogar', 'Detergentes', 1),
  ('Limpieza del hogar', 'Lavaplatos', 2),
  ('Cuidado personal', 'Jabón de tocador', 1)
) AS s(category, name, sort_order)
JOIN catalog.category c ON c.name = s.category;

INSERT INTO catalog.partner (product_line_id, code, name, sort_order)
SELECT l.product_line_id, p.code, p.name, p.sort_order
FROM (VALUES
  ('confectionery', 'ALI-001', 'Aliado de Ejemplo Dulce', 1),
  ('confectionery', 'ALI-002', 'Aliado Ficticio Cacao', 2),
  ('food', 'ALI-003', 'Aliado de Ejemplo Despensa', 1),
  ('cleaning', 'ALI-004', 'Aliado Ficticio Limpio', 1)
) AS p(line, code, name, sort_order)
JOIN catalog.product_line l ON l.code = p.line;

INSERT INTO catalog.brand (partner_id, name)
SELECT p.partner_id, b.name
FROM (VALUES
  ('ALI-001', 'Marca Avena Feliz'),
  ('ALI-001', 'Marca Crujiente'),
  ('ALI-002', 'Marca Cacao Andino'),
  ('ALI-003', 'Marca Granero'),
  ('ALI-003', 'Marca Fruta Viva'),
  ('ALI-004', 'Marca Espuma'),
  ('ALI-004', 'Marca Pétalo')
) AS b(partner, name)
JOIN catalog.partner p ON p.code = b.partner;

INSERT INTO catalog.product (brand_id, segment_id, commercial_name, slug, description)
SELECT b.brand_id, s.segment_id, p.name, p.slug, p.description
FROM (VALUES
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de avena y miel', 'galletas-de-avena-y-miel', 'Galletas horneadas de avena con miel. Producto de ejemplo.'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de limón', 'galletas-de-limon', NULL),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de soda', 'galletas-de-soda', NULL),
  ('Marca Cacao Andino', 'Chocolates', 'Chocolatina con maní', 'chocolatina-con-mani', NULL),
  ('Marca Cacao Andino', 'Caramelos', 'Caramelos de café', 'caramelos-de-cafe', NULL),
  ('Marca Granero', 'Arroz', 'Arroz blanco premium', 'arroz-blanco-premium', NULL),
  ('Marca Granero', 'Pastas', NULL, 'pasta-espagueti', 'Sin nombre comercial: muestra el de su primera presentación.'),
  ('Marca Fruta Viva', 'Jugos', 'Jugo de maracuyá', 'jugo-de-maracuya', NULL),
  ('Marca Espuma', 'Detergentes', 'Detergente en polvo', 'detergente-en-polvo', NULL),
  ('Marca Espuma', 'Lavaplatos', 'Lavaplatos en crema limón', 'lavaplatos-en-crema-limon', NULL),
  ('Marca Pétalo', 'Jabón de tocador', 'Jabón de avena', 'jabon-de-avena', NULL)
) AS p(brand, segment, name, slug, description)
JOIN catalog.brand b ON b.name = p.brand
JOIN catalog.segment s ON s.name = p.segment;

INSERT INTO catalog.presentation (product_id, reference, short_name, packaging, units_per_box, sort_order)
SELECT p.product_id, r.reference, r.short_name, r.packaging, r.units_per_box, r.sort_order
FROM (VALUES
  ('galletas-de-avena-y-miel', 'REF-0001', 'GALL AVENA MIEL X6', 'Paquete de 6 unidades', 24, 1),
  ('galletas-de-avena-y-miel', 'REF-0002', 'GALL AVENA MIEL X12', 'Paquete de 12 unidades', 12, 2),
  ('galletas-de-limon', 'REF-0003', 'GALL LIMON X6', 'Paquete de 6 unidades', 24, 1),
  ('galletas-de-soda', 'REF-0004', 'GALL SODA TACO X3', 'Taco de 3 unidades', 30, 1),
  ('galletas-de-soda', 'REF-0005', 'GALL SODA FAMILIAR', 'Bolsa familiar', 10, 2),
  ('chocolatina-con-mani', 'REF-0006', 'CHOCOL MANI X12', 'Plegadiza de 12 unidades', 20, 1),
  ('caramelos-de-cafe', 'REF-0007', 'CARAM CAFE X100', 'Bolsa de 100 unidades', 12, 1),
  ('arroz-blanco-premium', 'REF-0008', 'ARROZ PREMIUM 500G', 'Bolsa de 500 g', 25, 1),
  ('arroz-blanco-premium', 'REF-0009', 'ARROZ PREMIUM 1000G', 'Bolsa de 1000 g', 12, 2),
  ('pasta-espagueti', 'REF-0010', 'PASTA ESPAGUETI 250G', 'Paquete de 250 g', 40, 1),
  ('pasta-espagueti', 'REF-0011', 'PASTA ESPAGUETI 500G', 'Paquete de 500 g', 20, 2),
  ('jugo-de-maracuya', 'REF-0012', 'JUGO MARACUYA 200ML X6', 'Six pack de 200 ml', 4, 1),
  ('detergente-en-polvo', 'REF-0013', 'DETERG POLVO 500G', 'Bolsa de 500 g', 24, 1),
  ('detergente-en-polvo', 'REF-0014', 'DETERG POLVO 2KG', 'Bolsa de 2 kg', 6, 2),
  ('lavaplatos-en-crema-limon', 'REF-0015', 'LAVAPL CREMA LIMON 450G', 'Pote de 450 g', 12, 1),
  ('jabon-de-avena', 'REF-0016', 'JABON AVENA X3', 'Paquete de 3 barras', 24, 1)
) AS r(slug, reference, short_name, packaging, units_per_box, sort_order)
JOIN catalog.product p ON p.slug = r.slug;

-- Stock ficticio. REF-0004, REF-0006, REF-0007 y REF-0012 en cero: agotadas. La chocolatina, los caramelos y el jugo
-- quedan agotados del todo; las galletas de soda, solo en una presentación.
INSERT INTO catalog.presentation_stock (presentation_id, boxes_in_stock, synced_at)
SELECT p.presentation_id, s.boxes, now()
FROM (VALUES
  ('REF-0001', 40), ('REF-0002', 15), ('REF-0003', 8), ('REF-0004', 0), ('REF-0005', 22),
  ('REF-0006', 0), ('REF-0007', 0), ('REF-0008', 60), ('REF-0009', 35), ('REF-0010', 50),
  ('REF-0011', 18), ('REF-0012', 0), ('REF-0013', 30), ('REF-0014', 9), ('REF-0015', 14),
  ('REF-0016', 27)
) AS s(reference, boxes)
JOIN catalog.presentation p ON p.reference = s.reference;
