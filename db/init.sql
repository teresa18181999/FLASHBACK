-- El esquema seleccionado para esta conexión debe corresponder a DB_NAME.
-- Todas las fechas DATETIME se guardan y se interpretan como UTC.

SET NAMES utf8mb4;

CREATE TABLE usuarios (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    nombre VARCHAR(80) NOT NULL,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(60) NOT NULL,
    bio TEXT NULL,
    avatar_ruta VARCHAR(1024) NULL,
    rol ENUM('USUARIO', 'ADMIN') NOT NULL DEFAULT 'USUARIO',
    bloqueado BOOLEAN NOT NULL DEFAULT FALSE,
    mostrar_nombre_fotos BOOLEAN NOT NULL DEFAULT TRUE,
    avisos_app BOOLEAN NOT NULL DEFAULT TRUE,
    fecha_alta DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_usuarios_email UNIQUE (email)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE tipos_evento (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    nombre VARCHAR(40) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_tipos_evento_nombre UNIQUE (nombre)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE eventos (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    tipo_id BIGINT UNSIGNED NOT NULL,
    anfitrion_id BIGINT UNSIGNED NOT NULL,
    nombre VARCHAR(120) NOT NULL,
    fecha_inicio DATETIME(6) NOT NULL,
    hora_revelado DATETIME(6) NOT NULL,
    max_fotos TINYINT UNSIGNED NOT NULL DEFAULT 10,
    codigo_invitacion VARCHAR(7) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_eventos_codigo_invitacion UNIQUE (codigo_invitacion),
    KEY idx_eventos_anfitrion (anfitrion_id),
    KEY idx_eventos_tipo (tipo_id),
    KEY idx_eventos_revelado (hora_revelado),
    CONSTRAINT chk_eventos_max_fotos CHECK (max_fotos BETWEEN 1 AND 24),
    CONSTRAINT chk_eventos_fechas CHECK (hora_revelado >= fecha_inicio),
    CONSTRAINT chk_eventos_codigo CHECK (
        CHAR_LENGTH(codigo_invitacion) = 7
        AND codigo_invitacion REGEXP '^[A-Z0-9]{7}$'
    ),
    CONSTRAINT fk_eventos_tipo FOREIGN KEY (tipo_id)
        REFERENCES tipos_evento (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_eventos_anfitrion FOREIGN KEY (anfitrion_id)
        REFERENCES usuarios (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE participantes (
    evento_id BIGINT UNSIGNED NOT NULL,
    usuario_id BIGINT UNSIGNED NOT NULL,
    estado ENUM('ACTIVO', 'EXPULSADO') NOT NULL DEFAULT 'ACTIVO',
    disparos_realizados TINYINT UNSIGNED NOT NULL DEFAULT 0,
    fecha_union DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (evento_id, usuario_id),
    KEY idx_participantes_usuario (usuario_id),
    CONSTRAINT chk_participantes_disparos CHECK (disparos_realizados <= 24),
    CONSTRAINT fk_participantes_evento FOREIGN KEY (evento_id)
        REFERENCES eventos (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_participantes_usuario FOREIGN KEY (usuario_id)
        REFERENCES usuarios (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE retos (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    evento_id BIGINT UNSIGNED NOT NULL,
    descripcion VARCHAR(240) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_retos_evento_id UNIQUE (evento_id, id),
    KEY idx_retos_evento (evento_id),
    CONSTRAINT fk_retos_evento FOREIGN KEY (evento_id)
        REFERENCES eventos (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE fotos (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    evento_id BIGINT UNSIGNED NOT NULL,
    usuario_id BIGINT UNSIGNED NOT NULL,
    reto_id BIGINT UNSIGNED NULL,
    numero_disparo TINYINT UNSIGNED NOT NULL,
    ruta VARCHAR(1024) NOT NULL,
    fecha DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    retirada BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    CONSTRAINT uq_fotos_evento_usuario_disparo UNIQUE (evento_id, usuario_id, numero_disparo),
    CONSTRAINT uq_fotos_evento_id UNIQUE (evento_id, id),
    KEY idx_fotos_participante (evento_id, usuario_id),
    KEY idx_fotos_evento_fecha (evento_id, fecha),
    KEY idx_fotos_evento_reto (evento_id, reto_id),
    CONSTRAINT chk_fotos_numero_disparo CHECK (numero_disparo BETWEEN 1 AND 24),
    CONSTRAINT fk_fotos_participante FOREIGN KEY (evento_id, usuario_id)
        REFERENCES participantes (evento_id, usuario_id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_fotos_reto FOREIGN KEY (evento_id, reto_id)
        REFERENCES retos (evento_id, id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE votos (
    evento_id BIGINT UNSIGNED NOT NULL,
    usuario_id BIGINT UNSIGNED NOT NULL,
    foto_id BIGINT UNSIGNED NOT NULL,
    fecha DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (evento_id, usuario_id),
    KEY idx_votos_foto (evento_id, foto_id),
    CONSTRAINT fk_votos_participante FOREIGN KEY (evento_id, usuario_id)
        REFERENCES participantes (evento_id, usuario_id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_votos_foto FOREIGN KEY (evento_id, foto_id)
        REFERENCES fotos (evento_id, id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE reportes (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    foto_id BIGINT UNSIGNED NOT NULL,
    usuario_id BIGINT UNSIGNED NOT NULL,
    motivo VARCHAR(500) NOT NULL,
    estado ENUM('PENDIENTE', 'IGNORADO', 'RESUELTO') NOT NULL DEFAULT 'PENDIENTE',
    fecha DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_reportes_foto_usuario UNIQUE (foto_id, usuario_id),
    KEY idx_reportes_estado_fecha (estado, fecha),
    KEY idx_reportes_usuario (usuario_id),
    CONSTRAINT chk_reportes_motivo CHECK (CHAR_LENGTH(TRIM(motivo)) > 0),
    CONSTRAINT fk_reportes_foto FOREIGN KEY (foto_id)
        REFERENCES fotos (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_reportes_usuario FOREIGN KEY (usuario_id)
        REFERENCES usuarios (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO tipos_evento (id, nombre) VALUES
    (1, 'Viaje'),
    (2, 'Fiesta'),
    (3, 'Boda'),
    (4, 'Cumple'),
    (5, 'Festival'),
    (6, 'Otro');

-- Cuentas de prueba: la contraseña común es "Flashback2026" (solo para desarrollo local).
-- El hash es BCrypt; no se guarda ninguna contraseña en claro.
INSERT INTO usuarios (id, nombre, email, password_hash, bio, rol) VALUES
    (1, 'Administración Flashback', 'admin@flashback.app',
     '$2a$10$i0Dg7Iu7mgsoXbWS7JlgTeLurAicjF/oh.WqcHJKQ40FDwkPU5ahm',
     'Cuenta ADMIN para pruebas locales.', 'ADMIN'),
    (2, 'Teresa Pedrero', 'teresa@gmail.com',
     '$2a$10$i0Dg7Iu7mgsoXbWS7JlgTeLurAicjF/oh.WqcHJKQ40FDwkPU5ahm',
     'Anfitriona de Escapada a Lisboa.', 'USUARIO'),
    (3, 'Lucía García', 'lucia@gmail.com',
     '$2a$10$i0Dg7Iu7mgsoXbWS7JlgTeLurAicjF/oh.WqcHJKQ40FDwkPU5ahm',
     'Anfitriona de Cumple de Lucía.', 'USUARIO'),
    (4, 'Javi Pérez', 'javi@gmail.com',
     '$2a$10$i0Dg7Iu7mgsoXbWS7JlgTeLurAicjF/oh.WqcHJKQ40FDwkPU5ahm',
     'Participante de prueba.', 'USUARIO'),
    (5, 'Nora Sánchez', 'nora@gmail.com',
     '$2a$10$i0Dg7Iu7mgsoXbWS7JlgTeLurAicjF/oh.WqcHJKQ40FDwkPU5ahm',
     'Participante de prueba.', 'USUARIO');

INSERT INTO eventos (id, tipo_id, anfitrion_id, nombre, fecha_inicio, hora_revelado, max_fotos, codigo_invitacion) VALUES
    (1001, 1, 2, 'Escapada a Lisboa', UTC_TIMESTAMP(6) - INTERVAL 1 DAY,
     UTC_TIMESTAMP(6) + INTERVAL 2 DAY, 10, 'LISBOA1'),
    (1002, 4, 3, 'Cumple de Lucía', UTC_TIMESTAMP(6) - INTERVAL 4 DAY,
     UTC_TIMESTAMP(6) - INTERVAL 1 DAY, 10, 'LUCIA24');

INSERT INTO participantes (evento_id, usuario_id, estado, disparos_realizados) VALUES
    (1001, 2, 'ACTIVO', 2),
    (1001, 3, 'ACTIVO', 1),
    (1001, 4, 'ACTIVO', 1),
    (1001, 5, 'ACTIVO', 1),
    (1002, 2, 'ACTIVO', 2),
    (1002, 3, 'ACTIVO', 2),
    (1002, 4, 'ACTIVO', 2),
    (1002, 5, 'ACTIVO', 2);

INSERT INTO retos (id, evento_id, descripcion) VALUES
    (2001, 1001, 'Foto con un local'),
    (2002, 1001, 'El mejor paisaje'),
    (2003, 1001, 'La comida más rara'),
    (2101, 1002, 'El brindis'),
    (2102, 1002, 'Foto con un desconocido'),
    (2103, 1002, 'El mejor baile');

INSERT INTO fotos (id, evento_id, usuario_id, reto_id, numero_disparo, ruta, fecha) VALUES
    (3001, 1001, 2, 2001, 1, 'seed-photos/lisboa-01.svg', UTC_TIMESTAMP(6) - INTERVAL 12 HOUR),
    (3002, 1001, 2, 2002, 2, 'seed-photos/lisboa-02.svg', UTC_TIMESTAMP(6) - INTERVAL 11 HOUR),
    (3003, 1001, 3, 2003, 1, 'seed-photos/lisboa-03.svg', UTC_TIMESTAMP(6) - INTERVAL 10 HOUR),
    (3004, 1001, 4, NULL, 1, 'seed-photos/lisboa-04.svg', UTC_TIMESTAMP(6) - INTERVAL 9 HOUR),
    (3005, 1001, 5, NULL, 1, 'seed-photos/lisboa-05.svg', UTC_TIMESTAMP(6) - INTERVAL 8 HOUR),
    (3101, 1002, 3, 2101, 1, 'seed-photos/cumple-01.svg', UTC_TIMESTAMP(6) - INTERVAL 2 DAY),
    (3102, 1002, 3, 2103, 2, 'seed-photos/cumple-02.svg', UTC_TIMESTAMP(6) - INTERVAL 2 DAY),
    (3103, 1002, 2, 2102, 1, 'seed-photos/cumple-03.svg', UTC_TIMESTAMP(6) - INTERVAL 2 DAY),
    (3104, 1002, 2, NULL, 2, 'seed-photos/cumple-04.svg', UTC_TIMESTAMP(6) - INTERVAL 2 DAY),
    (3105, 1002, 4, 2103, 1, 'seed-photos/cumple-05.svg', UTC_TIMESTAMP(6) - INTERVAL 2 DAY),
    (3106, 1002, 4, NULL, 2, 'seed-photos/cumple-06.svg', UTC_TIMESTAMP(6) - INTERVAL 2 DAY),
    (3107, 1002, 5, 2102, 1, 'seed-photos/cumple-07.svg', UTC_TIMESTAMP(6) - INTERVAL 2 DAY),
    (3108, 1002, 5, NULL, 2, 'seed-photos/cumple-08.svg', UTC_TIMESTAMP(6) - INTERVAL 2 DAY);

-- Tres votos para la foto ganadora de Lucía; Lucía vota otra foto y no se vota a sí misma.
INSERT INTO votos (evento_id, usuario_id, foto_id) VALUES
    (1002, 2, 3101),
    (1002, 3, 3104),
    (1002, 4, 3101),
    (1002, 5, 3101);

INSERT INTO reportes (id, foto_id, usuario_id, motivo, estado, fecha) VALUES
    (4001, 3105, 5, 'La imagen podría no corresponder al reto indicado.', 'PENDIENTE',
     UTC_TIMESTAMP(6) - INTERVAL 1 DAY);
