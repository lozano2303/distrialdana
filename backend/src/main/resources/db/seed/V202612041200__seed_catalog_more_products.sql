-- Semilla de local y QA: más productos para el Aliado de Ejemplo Dulce, para probar listas largas en la web y en la
-- app de campo (desplazarse, "Cargar más" y la barra lateral de segmentos). Todo ficticio, como en
-- V202611301100__seed_catalog.sql. Cada tanto, una presentación sin stock, para probar soldOut.

INSERT INTO catalog.product (brand_id, segment_id, commercial_name, slug)
SELECT b.brand_id, s.segment_id, p.name, p.slug
FROM (VALUES
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de coco', 'galletas-de-coco'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de chocolate', 'galletas-de-chocolate'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de vainilla', 'galletas-de-vainilla'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de mantequilla', 'galletas-de-mantequilla'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de fresa', 'galletas-de-fresa'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de canela', 'galletas-de-canela'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de arequipe', 'galletas-de-arequipe'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas con chips', 'galletas-con-chips'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de naranja', 'galletas-de-naranja'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de café', 'galletas-de-cafe'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de maní', 'galletas-de-mani'),
  ('Marca Avena Feliz', 'Galletas dulces', 'Galletas de banano', 'galletas-de-banano'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de queso', 'galletas-de-queso'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas integrales', 'galletas-integrales'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de ajonjolí', 'galletas-de-ajonjoli'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de sal marina', 'galletas-de-sal-marina'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de cebolla', 'galletas-de-cebolla'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de orégano', 'galletas-de-oregano'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de mantequilla salada', 'galletas-de-mantequilla-salada'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de linaza', 'galletas-de-linaza'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas tipo saltín', 'galletas-tipo-saltin'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de ajo', 'galletas-de-ajo'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de pimienta', 'galletas-de-pimienta'),
  ('Marca Crujiente', 'Galletas saladas', 'Galletas de avena salada', 'galletas-de-avena-salada')
) AS p(brand, segment, name, slug)
JOIN catalog.brand b ON b.name = p.brand
JOIN catalog.segment s ON s.name = p.segment;

INSERT INTO catalog.presentation (product_id, reference, short_name, packaging, units_per_box, sort_order)
SELECT p.product_id, r.reference, r.short_name, r.packaging, r.units_per_box, 1
FROM (VALUES
  ('galletas-de-coco', 'REF-0101', 'GALL COCO X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-chocolate', 'REF-0102', 'GALL CHOCOLATE X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-vainilla', 'REF-0103', 'GALL VAINILLA X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-mantequilla', 'REF-0104', 'GALL MANTEQUILLA X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-fresa', 'REF-0105', 'GALL FRESA X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-canela', 'REF-0106', 'GALL CANELA X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-arequipe', 'REF-0107', 'GALL AREQUIPE X6', 'Paquete de 6 unidades', 24),
  ('galletas-con-chips', 'REF-0108', 'GALL CON CHIPS X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-naranja', 'REF-0109', 'GALL NARANJA X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-cafe', 'REF-0110', 'GALL CAFE X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-mani', 'REF-0111', 'GALL MANI X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-banano', 'REF-0112', 'GALL BANANO X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-queso', 'REF-0113', 'GALL QUESO X6', 'Paquete de 6 unidades', 24),
  ('galletas-integrales', 'REF-0114', 'GALL INTEGRALES X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-ajonjoli', 'REF-0115', 'GALL AJONJOLI X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-sal-marina', 'REF-0116', 'GALL SAL MARINA X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-cebolla', 'REF-0117', 'GALL CEBOLLA X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-oregano', 'REF-0118', 'GALL OREGANO X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-mantequilla-salada', 'REF-0119', 'GALL MANTEQUILLA SALADA X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-linaza', 'REF-0120', 'GALL LINAZA X6', 'Paquete de 6 unidades', 24),
  ('galletas-tipo-saltin', 'REF-0121', 'GALL SALTIN X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-ajo', 'REF-0122', 'GALL AJO X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-pimienta', 'REF-0123', 'GALL PIMIENTA X6', 'Paquete de 6 unidades', 24),
  ('galletas-de-avena-salada', 'REF-0124', 'GALL AVENA SALADA X6', 'Paquete de 6 unidades', 24)
) AS r(slug, reference, short_name, packaging, units_per_box)
JOIN catalog.product p ON p.slug = r.slug;

INSERT INTO catalog.presentation_stock (presentation_id, boxes_in_stock, synced_at)
SELECT p.presentation_id, s.boxes, now()
FROM (VALUES
  ('REF-0101', 10), ('REF-0102', 17), ('REF-0103', 24), ('REF-0104', 31), ('REF-0105', 38), ('REF-0106', 45),
  ('REF-0107', 7), ('REF-0108', 0), ('REF-0109', 21), ('REF-0110', 28), ('REF-0111', 35), ('REF-0112', 42),
  ('REF-0113', 4), ('REF-0114', 11), ('REF-0115', 18), ('REF-0116', 0), ('REF-0117', 32), ('REF-0118', 39),
  ('REF-0119', 46), ('REF-0120', 8), ('REF-0121', 15), ('REF-0122', 22), ('REF-0123', 29), ('REF-0124', 0)
) AS s(reference, boxes)
JOIN catalog.presentation p ON p.reference = s.reference;
