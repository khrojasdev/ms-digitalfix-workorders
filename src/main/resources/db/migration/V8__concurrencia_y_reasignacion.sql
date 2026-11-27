-- Control de concurrencia optimista: cada cambio de la orden sube la version.
-- Si dos personas asignan o cambian la misma orden a la vez, la segunda
-- escritura falla (409) en lugar de pisar a la primera sin que nadie se entere.
ALTER TABLE ordenes_trabajo ADD version_fila NUMBER(19) DEFAULT 0 NOT NULL;

-- Busqueda de las ordenes activas de un tecnico (para no desactivarlo si
-- todavia tiene trabajo a cargo).
CREATE INDEX idx_ordenes_tecnico_estado ON ordenes_trabajo (tecnico_id, estado);

-- El nuevo estado POR_REASIGNAR no requiere cambio de esquema: estado es
-- VARCHAR2(50) sin restriccion de valores.
