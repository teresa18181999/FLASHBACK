-- Ejecutar una vez en la base de datos existente antes de desplegar el backend nuevo.
ALTER TABLE usuarios ADD COLUMN avatar_ruta VARCHAR(1024) NULL;