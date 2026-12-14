-- SOLO local y QA: stock ficticio por agencia, en vez del que las semillas anteriores dejaban para toda la empresa.

-- En una base nueva todavía no hay agencias (las crea el administrador): dos de ejemplo, para que haya dónde tener stock
INSERT INTO locations.agency (name, municipality_id, is_headquarters)
SELECT a.name, a.municipality_id, a.headquarters
FROM (VALUES
  ('Agencia de Ejemplo Norte', (SELECT min(municipality_id) FROM locations.municipality), true),
  ('Agencia de Ejemplo Sur', (SELECT max(municipality_id) FROM locations.municipality), false)
) AS a(name, municipality_id, headquarters)
WHERE NOT EXISTS (SELECT 1 FROM locations.agency);

-- La primera agencia queda como en las semillas anteriores; las demás, con otras cantidades, para que se note el cambio
-- de agencia. Agotadas en todas: REF-0004, 0006, 0007, 0012, 0108, 0116 y 0124. Las presentaciones creadas a mano en
-- local también reciben stock.
INSERT INTO catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock, synced_at)
SELECT p.presentation_id, a.agency_id,
  CASE
    WHEN s.boxes = 0 THEN 0
    WHEN s.boxes IS NOT NULL AND a.position = 1 THEN s.boxes
    WHEN abs(hashtext(p.reference || ':' || a.position)) % 6 = 0 THEN 0
    ELSE 1 + abs(hashtext(p.reference || '/' || a.position)) % 45
  END,
  now()
FROM catalog.presentation p
LEFT JOIN (VALUES
  ('REF-0001', 40), ('REF-0002', 15), ('REF-0003', 8), ('REF-0004', 0), ('REF-0005', 22),
  ('REF-0006', 0), ('REF-0007', 0), ('REF-0008', 60), ('REF-0009', 35), ('REF-0010', 50),
  ('REF-0011', 18), ('REF-0012', 0), ('REF-0013', 30), ('REF-0014', 9), ('REF-0015', 14),
  ('REF-0016', 27),
  ('REF-0101', 10), ('REF-0102', 17), ('REF-0103', 24), ('REF-0104', 31), ('REF-0105', 38), ('REF-0106', 45),
  ('REF-0107', 7), ('REF-0108', 0), ('REF-0109', 21), ('REF-0110', 28), ('REF-0111', 35), ('REF-0112', 42),
  ('REF-0113', 4), ('REF-0114', 11), ('REF-0115', 18), ('REF-0116', 0), ('REF-0117', 32), ('REF-0118', 39),
  ('REF-0119', 46), ('REF-0120', 8), ('REF-0121', 15), ('REF-0122', 22), ('REF-0123', 29), ('REF-0124', 0)
) AS s(reference, boxes) ON s.reference = p.reference
CROSS JOIN (SELECT agency_id, row_number() OVER (ORDER BY agency_id) AS position FROM locations.agency) a;
