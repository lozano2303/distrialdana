-- Una línea sobre el aliado, para la franja de su página (12-ux-ui/catalog-redesign.md, E2). Opcional.
ALTER TABLE "catalog"."partner" ADD COLUMN "description" varchar(200);

COMMENT ON COLUMN "catalog"."partner"."description" IS 'Una línea sobre el aliado, para la franja de su página. Opcional';
