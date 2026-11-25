-- Catálogos iniciales del módulo security (distrialdana-docs, 06-data/data-dictionary.md).
-- Son datos de la plataforma, no de la empresa: van en una migración (06-data/migration-strategy.md#datos-iniciales).
-- Los permisos se cargan con los módulos que los usan.

INSERT INTO security.user_status (code, name, description) VALUES
  ('pending_activation', 'Pendiente de activación', 'Se registró y todavía no confirma su correo con el código'),
  ('active',             'Activo',                  'Puede iniciar sesión y usar la plataforma'),
  ('suspended',          'Suspendido',              'Un administrador le quitó el acceso mientras revisa su caso'),
  ('locked',             'Bloqueado',               'Superó los intentos fallidos de inicio de sesión'),
  ('inactive',           'Inactivo',                'Ya no usa la plataforma. No se borra: se conserva su historial');

-- Coordinador de mercadeo, aprobador de órdenes de compra y quien elabora órdenes:
-- rol o permiso (por confirmar). Cualquiera de las dos es una fila de datos en una migración nueva.
INSERT INTO security.role (code, name, description, user_type) VALUES
  ('admin',           'Administrador',     'Gestiona usuarios, roles y configuración, e importa los datos del ERP', 'internal'),
  ('sales_advisor',   'Asesor comercial',  'Muestra el catálogo a los clientes y atiende sus cotizaciones',        'internal'),
  ('billing',         'Facturación',       'Personal de facturación',                                               'internal'),
  ('merchandiser',    'Mercaderista',      'Visita a los clientes en sus rutas y registra las visitas',            'internal'),
  ('treasury',        'Tesorería',         'Recibe y verifica las órdenes de compra aprobadas para pagarlas',      'internal'),
  ('human_resources', 'Recursos humanos',  'Gestiona las PQRSF, las postulaciones y los mensajes de contacto',      'internal'),
  ('customer',        'Cliente',           'Consulta el catálogo y solicita cotizaciones desde la web del cliente', 'customer');
