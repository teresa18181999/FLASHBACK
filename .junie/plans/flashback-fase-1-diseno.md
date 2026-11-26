---
sessionId: session-261124-105524-13tz
---

# Alcance

### Fase actual
Fase 2 y su corrección de semillas quedaron registradas en `8f935e4` y `c51543b`; fase 3 y sus correcciones en `1f8570d`, `027ede8` y `4671756`; fase 4 en `5535126`; fase 5 en `d83d08d`; y los archivos de despliegue en `86e26c4`. La suite pasa con JDK 24 compilando para Java 21 (49 tests en fase 5); la validación con JDK 21 en Docker queda a cargo de la arquitecta. Fase 5 completada; no iniciar fase 6 hasta autorización expresa. `WIREFRAMES Y PAUTAS/` permanece sin modificar.

### Resultado previsto
Flashback seguirá Java 21, Maven/WAR, Tomcat 10, Servlets Jakarta, Jackson, JDBC con `PreparedStatement`, HikariCP, MySQL 8 y frontend HTML/CSS/JavaScript. Contraseñas con BCrypt, sesión HTTP y roles `USUARIO`/`ADMIN`; configuración exclusivamente por las seis variables indicadas. Las fotos se almacenarán como archivos privados, no como BLOB.

Los wireframes A–E de móvil, iPad y PC son la referencia visual: navegación inferior en móvil, lateral en iPad/PC; estados vacíos, carga y errores; cuenta atrás y carrete polaroid. La paleta procede de `WIREFRAMES Y PAUTAS/wireframes movil/Paleta y tipografía.png`. Las imágenes ilustrativas de eventos en curso serán recursos genéricos, nunca fotos reales no reveladas.

### Reglas y límites
- Sin galería ni selector de archivos para fotos del evento, pese a la opción contradictoria del wireframe de bienvenida. Cámara web en directo; tras disparar, solo «Foto guardada · te quedan X». Una API web no puede demostrar criptográficamente que un cliente manipulado haya usado la cámara: se aplicarán controles de interfaz y validación del contenido, sin prometer esa garantía.
- Antes del revelado, solo cantidades y números de disparo; ninguna imagen ni ruta, tampoco para autores o administradores. La moderación solo muestra imágenes reveladas. Tras el revelado, fotos y votos son accesibles a participantes; la administración puede acceder a las fotos reportadas.
- Solo participantes activos capturan y votan; un voto por usuario y evento. El autor solo elimina después del revelado; el anfitrión puede hacerlo después del revelado, salvo eliminación completa del evento o expulsión. Los bloqueados no acceden, incluso con una sesión previa.
- Según `wireframes ipad/B9 · Confirmar expulsión (modal).png`, la expulsión impide reingresar con el código y retira sus fotos. Se confirmará en la interfaz antes de ejecutarla.
- Como propuesta, se permiten disparos desde el inicio hasta el instante anterior al revelado; en caso de empate se muestran todas las fotos empatadas, y sin votos no hay ganadora. Los retos se consideran cumplidos si tienen al menos una foto visible asociada.
- Los diseños también muestran preferencias de privacidad, avisos de revelado, cambio de avatar, recuperación de contraseña, descarga ZIP y exportación CSV. Se incluirán en el alcance de las fases correspondientes; para avisos se propone notificación dentro de la aplicación abierta, sin prometer correo ni push. La recuperación de contraseña y el cambio de avatar necesitan definir su mecanismo antes de implementarse; no se simularán como funciones operativas.

### Fases posteriores, sujetas a aprobación
2. `db/init.sql` y pool. 3. Modelo, DTO y DAO con pruebas. 4. Servicios y pruebas. 5. REST, sesiones y roles. 6. Frontend A–D. 7. Administración E. 8. README y repaso de rúbrica. Se registrarán prompts, decisiones y correcciones en `AI_WORKFLOW.md` y se harán commits pequeños al finalizar cada paso autorizado. No se crean Dockerfile, Compose, `.env` ni `.env.example`.

# Estructura y arquitectura

### Situación actual
La raíz contiene únicamente `WIREFRAMES Y PAUTAS/`; no hay código ni implementaciones previas que reutilizar. Se han leído las cinco páginas de `Entrega 1 con IA - Acceso a datos (1).pdf` y las capturas A–E, los detalles B1–B9 de iPad, las tres láminas de título y la paleta.

### Estructura propuesta
```text
FLASHBACK/
├── WIREFRAMES Y PAUTAS/          # existente; inalterada
├── pom.xml
├── .gitignore
├── AI_WORKFLOW.md
├── README.md
├── db/init.sql
└── src/
    ├── main/
    │   ├── java/com/flashback/
    │   │   ├── config/           # entorno, HikariCP y arranque/cierre
    │   │   ├── controller/       # servlets REST
    │   │   ├── filter/           # sesión, autorización y protección HTTP
    │   │   ├── service/          # reglas y transacciones
    │   │   ├── dao/              # contratos JDBC y sus implementaciones
    │   │   ├── dto/              # entradas/salidas entre capas
    │   │   ├── model/            # tipos internos, no expuestos
    │   │   ├── exception/        # errores de dominio y persistencia
    │   │   └── storage/          # archivos privados y limpieza
    │   └── webapp/
    │       ├── WEB-INF/web.xml
    │       ├── index.html
    │       ├── pages/            # acceso, eventos, cámara, perfil y admin
    │       └── assets/{css,js,img}/
    └── test/
        ├── java/com/flashback/   # DAO, servicios y controladores
        └── resources/            # fixtures compatibles con H2
```

### Decisiones
- `controller → service → dao → BD`; contratos entre capas mediante DTO, con entidades y rutas físicas nunca serializadas. El controlador valida forma y tipos; el servicio valida permisos y reglas; el DAO usa consultas parametrizadas sin concatenación SQL, `try-with-resources` y conexiones HikariCP.
- El servicio comparte una misma conexión y transacción entre DAO cuando una operación afecta a varias tablas. Se bloquea la fila de participación al asignar número y consumir cuota; restricciones únicas adicionales evitan carreras. La cuota consumida no se recupera al borrar una foto.
- Guardar archivos fuera del directorio público del WAR con nombres generados por servidor; validar tamaño, formato y contenido. Un servlet de contenido binario consulta el servicio antes de cada acceso y no revela rutas. Subida multipart; la API responde JSON salvo descarga de imagen, ZIP o CSV.
- Por tu elección, después de confirmar un borrado en BD se eliminan inmediatamente sus archivos. Un fallo de disco puede dejar archivos huérfanos: registrarlo sin revelar datos sensibles y documentar su revisión y limpieza manual. Ante una inserción fallida, limpiar el archivo recién escrito de forma compensatoria; esta estrategia no garantiza atomicidad BD/disco.
- Sesión renovada al iniciar sesión, cookie `HttpOnly`, `SameSite` y `Secure` bajo HTTPS, protección CSRF para mutaciones y control de rol/participación en servidor. La cámara y el lector QR precisan contexto seguro: HTTPS o `localhost`, sujeto a compatibilidad del navegador.
- Fechas de revelado como instantes UTC; comprobaciones con reloj del servidor y conversión a hora local en interfaz. H2 en modo MySQL para DAO; mantener fixtures compatibles y validar también el DDL real en MySQL 8, ya que H2 no garantiza compatibilidad total.

```mermaid
graph LR
  Navegador -->|fetch y sesion| Controlador
  Controlador --> Servicio
  Servicio --> DAO
  DAO -->|HikariCP JDBC| MySQL
  Servicio --> Almacen[Archivos privados]
```

### Variables y puertos
Obligatorias: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `UPLOADS_DIR`; sin valores de credenciales o URL hardcodeados. Tomcat escucha normalmente en `8080`; MySQL normalmente en `3306`, configurable mediante `DB_PORT`. Los puertos publicados y el contexto HTTPS los decides tú en tu despliegue. El directorio de fotos también necesita persistencia externa para no perder archivos.

# Modelo E/R

### Diagrama propuesto
```mermaid
erDiagram
    USUARIOS ||--o{ EVENTOS : anfitriona
    TIPOS_EVENTO ||--o{ EVENTOS : clasifica
    USUARIOS ||--o{ PARTICIPANTES : participa
    EVENTOS ||--o{ PARTICIPANTES : tiene
    EVENTOS ||--o{ RETOS : contiene
    PARTICIPANTES ||--o{ FOTOS : realiza
    RETOS o|--o{ FOTOS : asocia
    PARTICIPANTES ||--o| VOTOS : emite
    FOTOS ||--o{ VOTOS : recibe
    FOTOS ||--o{ REPORTES : recibe
    USUARIOS ||--o{ REPORTES : presenta

    USUARIOS {
        bigint id PK
        varchar nombre
        varchar email UK
        varchar password_hash
        text bio
        varchar rol
        boolean bloqueado
        datetime fecha_alta
    }
    TIPOS_EVENTO {
        bigint id PK
        varchar nombre UK
    }
    EVENTOS {
        bigint id PK
        bigint tipo_id FK
        bigint anfitrion_id FK
        varchar nombre
        datetime fecha_inicio
        datetime hora_revelado
        int max_fotos
        char codigo_invitacion UK
    }
    PARTICIPANTES {
        bigint evento_id PK,FK
        bigint usuario_id PK,FK
        varchar estado
        int disparos_realizados
        datetime fecha_union
    }
    RETOS {
        bigint id PK
        bigint evento_id FK
        varchar descripcion
    }
    FOTOS {
        bigint id PK
        bigint evento_id FK
        bigint usuario_id FK
        bigint reto_id FK
        int numero_disparo
        varchar ruta
        datetime fecha
    }
    VOTOS {
        bigint evento_id PK,FK
        bigint usuario_id PK,FK
        bigint foto_id FK
        datetime fecha
    }
    REPORTES {
        bigint id PK
        bigint foto_id FK
        bigint usuario_id FK
        varchar motivo
        varchar estado
        datetime fecha
    }
```

### Integridad y ciclo de vida
- `PARTICIPANTES(evento_id, usuario_id)` identifica también al anfitrión; `estado` distingue `ACTIVO` y `EXPULSADO`. La creación inserta evento y anfitrión atómicamente. La expulsión conserva la participación como prohibición y elimina sus fotos y votos.
- `max_fotos` entre 1 y 24, valor inicial 10; código único de exactamente siete caracteres, generado de forma segura y con reintento por colisión; correo único. `disparos_realizados` es monotónico y permite reservar el siguiente número aun si una foto se elimina.
- Unicidad de `(evento_id, usuario_id, numero_disparo)` en fotos. FK compuesta de foto a participación; FK compuesta de voto a participación y a `(evento_id, id)` de foto, garantizando que voto y foto pertenezcan al mismo evento. Una foto con reto solo puede apuntar a un reto de su evento; restringir el borrado de retos ya usados.
- `REPORTES` conserva estados `PENDIENTE`, `IGNORADO` y `RESUELTO`; una foto moderada se marca como retirada en lugar de eliminar su fila para conservar el historial, se elimina su archivo y deja de ser visible. El esquema incorporará el campo necesario. Al retirar cualquier foto se eliminan sus votos; los participantes podrán votar de nuevo.
- Borrado de evento: cascada de participantes, retos, fotos, votos y reportes, previa recopilación de rutas para borrar los archivos tras el commit. Borrado de usuario: propuesto borrar también sus eventos organizados y sus dependencias, sus participaciones, fotos, votos y reportes; la UI debe advertirlo. Tipos en uso: `RESTRICT`. Claves técnicas inmutables: `ON UPDATE RESTRICT`. La implementación concretará las FK y el orden de borrado sin depender de que una cascada borre archivos.
- `init.sql` incluirá DDL y datos de prueba coherentes: seis tipos, usuarios de prueba con hashes BCrypt y eventos antes y después del revelado; no almacenará contraseñas en claro.

# API REST

### Contrato general
Base `/api`; JSON UTF-8 y fechas ISO 8601 UTC. Respuestas sin entidades ni rutas físicas. `200` éxito, `201` creación, `400` entrada inválida, `401` sin sesión, `403` sin permiso o sin revelar, `404` recurso inexistente, `409` conflicto o cuota agotada, `500` fallo inesperado; error JSON uniforme con `code` y `message`. Los identificadores y roles se obtienen de la sesión, no de parámetros confiados al cliente.

### Acceso y cuenta
- `POST /auth/register`, `POST /auth/login`, `POST /auth/logout`; `GET /auth/session`.
- `GET /me`, `PATCH /me`, `DELETE /me`; `PUT /me/password` con contraseña actual; `GET /me/stats`, `GET /me/winning-photos`.
- `GET /me/preferences`, `PATCH /me/preferences`; `GET /me/photos.zip` descarga solo fotografías reveladas y accesibles. La recuperación de contraseña y el avatar quedan pendientes de concretar el mecanismo indicado en Alcance.

### Eventos e invitaciones
- `GET /event-types`; `GET /events?state=all|active|revealed`; `POST /events`; `GET /events/{eventId}`; `PATCH /events/{eventId}` y `DELETE /events/{eventId}` solo anfitrión.
- `POST /events/join` con `{ "code": "ABC1234" }`; el QR codifica ese código o un enlace de invitación y utiliza el mismo flujo. `GET /events/{eventId}/invitation` solo anfitrión; `GET /events/{eventId}/participants`; `DELETE /events/{eventId}/participants/{userId}` solo anfitrión.
- `GET /events/{eventId}/challenges`, `POST /events/{eventId}/challenges`, `PATCH /events/{eventId}/challenges/{challengeId}`, `DELETE /events/{eventId}/challenges/{challengeId}`; mutaciones solo anfitrión.

### Cámara, revelado y votos
- `GET /events/{eventId}/shots`: antes del revelado, exclusivamente conteos por participante y números de disparo. `POST /events/{eventId}/photos`: captura multipart con imagen y reto opcional; devuelve número y fotos restantes, nunca vista previa ni ruta. La cuota agotada devuelve `409` y «Ya has usado todas tus fotos».
- `GET /events/{eventId}/photos`: `403` antes del revelado; después, DTO de fotos sin ruta física, votos y retos. `GET /photos/{photoId}`: metadatos autorizados; `GET /photos/{photoId}/content`: imagen binaria autorizada; ambos `403` antes del revelado. `DELETE /photos/{photoId}` aplica las reglas de autor/anfitrión.
- `POST /events/{eventId}/votes` con `{ "photoId": 123 }`; `GET /events/{eventId}/results` devuelve ganadoras, votos y retos cumplidos, solo después del revelado.
- `POST /photos/{photoId}/reports` registra motivo tras el revelado y con acceso a la foto.

### Administración
Todas las rutas `/admin` requieren `ADMIN`: `GET /admin/stats`, `GET /admin/events`, `GET /admin/users` con búsqueda/filtros/paginación, `GET /admin/users/{userId}`, `PATCH /admin/users/{userId}/status` para bloquear/desbloquear y `DELETE /admin/users/{userId}`. `GET /admin/users.csv` exporta los usuarios. `GET /admin/reports?state=...`, `PATCH /admin/reports/{reportId}` para ignorar/resolver y `DELETE /admin/photos/{photoId}` para retirar la foto reportada; el contenido sigue pasando el control de revelado.

### Preferencias previstas
Persistir visibilidad del nombre en fotos y avisos en la aplicación; validar su aplicación en las respuestas. La opción de unirse solo con invitación requiere una definición funcional antes de implementarla, ya que el flujo principal ya requiere código o QR.

# Rúbrica y validación

### Cobertura y puntos que faltan
- El PDF exige al menos tres tablas, 1:N y N:M, DDL/DML, integridad, DAO CRUD, transacciones, excepciones, DTO, configuración externa y tests: el diseño los contempla. Los tests incluirán CRUD completo, claves duplicadas, inexistentes, errores y reglas límite.
- Para la máxima nota de interfaz se necesitan navegación funcional, CRUD de entidades principales, estados de carga y mensajes claros, además del aspecto responsive; se incorporan a las fases 6 y 7.
- Docker es responsabilidad tuya: Dockerfile, Compose, `.env` y `.env.example`; la máxima nota exige además red interna, healthcheck de BD, `depends_on: service_healthy` y volúmenes nombrados con persistencia demostrada. Conviene persistir también `UPLOADS_DIR`. No se puede dar por verificado hasta ejecutar tu configuración.
- La rúbrica pide README con diagrama de contenedores, pasos `.env.example` y `docker compose up --build -d`, credenciales de prueba y puertos. Tu instrucción excluye la parte Docker del README que yo escriba: tendrás que completarla tú. También te corresponde incorporar `.env.example`, comprobar el despliegue y entregar el ZIP sin `target/` ni `.git/`.
- La rúbrica exige `.gitignore`, historial descriptivo y `AI_WORKFLOW.md` con prompts, decisiones y correcciones/refactorizaciones manuales; se harán en fases autorizadas, no ahora.

### Comprobaciones previstas
- DAO JUnit 5/H2: CRUD, FK, unicidad, duplicados, inexistentes, rollback y cierre de recursos; comprobar DDL y DML sobre MySQL 8 real cuando esté disponible.
- Servicios JUnit 5/Mockito: límite 1–24, `409`, bloqueo, permisos, expulsión y reingreso, voto único y empate, fecha exacta de revelado, acceso a archivos y operación fallida. Añadir prueba de integración concurrente con conexiones reales para cuota y votos.
- REST: estado HTTP, sesión y CSRF; comprobar que ninguna respuesta previa al revelado contiene imágenes ni rutas y que el binario devuelve `403`, incluso a autor y administrador.
- Frontend: flujos A–E en 390×844, 834×1194 y 1280×832; carga, vacíos, errores, ausencia de galería o vista previa tras disparar, QR y falta de permiso de cámara. Verificar que no hay errores de consola.
- Archivos: simular fallo de escritura/borrado y comprobar la compensación, el registro y la limitación explícita de huérfanos; verificar que nunca son servidos directamente por Tomcat.

# Delivery Steps

### ✓ Step 1: Consolidar requisitos y referencias visuales
La fase 1 deja documentadas las reglas y referencias revisadas sin modificar el proyecto.

- Registrar el alcance funcional y las restricciones del PDF.
- Contrastar los wireframes A–E para móvil, iPad y PC.
- Señalar discrepancias, límites técnicos y responsabilidades externas.

### ✓ Step 2: Definir estructura, datos y contratos
La propuesta proporciona una arquitectura, un E/R y una API revisables por la arquitecta.

- Proponer paquetes Maven/WAR, capas y configuración externalizada.
- Detallar relaciones, restricciones, transacciones y protección de archivos.
- Enumerar endpoints, permisos, respuestas y reglas de revelado.

### ✓ Step 3: Cerrar trazabilidad y esperar aprobación
La fase 1 termina con una revisión de rúbrica y sin iniciar la fase 2.

- Identificar las comprobaciones y entregables de la rúbrica, incluidos los que corresponden a la arquitecta.
- Dejar explícitas las decisiones asumidas y los aspectos que necesitan definición antes de implementarse.
- Esperar autorización expresa para cualquier fase posterior; no crear archivos ni realizar commits durante este análisis.

### ✓ Step 4: Fase 2 — base de datos y pool
Implementar el esquema MySQL y el pool de conexiones según las decisiones aprobadas, sin avanzar al modelo, DAO ni servicios.

- Crear `db/init.sql` con DDL, restricciones y datos de prueba sin contraseñas en claro.
- Configurar el proyecto Maven mínimo y el pool HikariCP leyendo la configuración externa requerida.
- Validar compilación y revisar el SQL; comprobarlo en MySQL 8 si el servicio está disponible.
- Registrar prompts y decisiones en `AI_WORKFLOW.md`; realizar el commit solicitado al cerrar esta fase.

### ✓ Step 5: Corregir semillas y preparar fase 3
La arquitecta aprobó el esquema de fase 2, pidió actualizar sus datos e imágenes de prueba y autorizó iniciar la fase 3 después del commit de esta corrección.

- Actualizar `db/init.sql` con las cuentas y eventos solicitados, fotos, votos y reporte coherentes.
- Añadir recursos gráficos genéricos y copia idempotente a `UPLOADS_DIR` al arrancar.
- Verificar BCrypt frente a la contraseña de prueba, registrar la corrección en `AI_WORKFLOW.md` y hacer un commit separado.

### ✓ Step 6: Fase 3 — modelo, DTO y DAO
La implementación está en el commit `1f8570d`, con pruebas H2 añadidas. Se corrigió el hash BCrypt en `db/init.sql` y el commit `027ede8` registra la corrección; `.\mvnw.cmd -B test` con JDK 24 y destino Java 21 pasa las 11 pruebas (la ejecución inicial había fallado por el hash). JDK 21 no está instalado en este entorno: validar con esa versión antes de cerrar la fase; no iniciar servicios ni controladores REST hasta verificarla.

- Definir contratos y tipos para las entidades cubiertas por el esquema aprobado.
- Implementar operaciones DAO con `PreparedStatement`, recursos cerrados y soporte de conexión/transacciones.
- Probar CRUD, restricciones, duplicados, inexistentes y rollback; ejecutar la compilación.
- Registrar prompts y decisiones en `AI_WORKFLOW.md` y hacer un commit pequeño al cerrar la fase autorizada.

### ✓ Step 7: Fase 4 — servicios y reglas de negocio
Implementar los servicios con permisos, reglas, transacciones y pruebas Mockito. La fase 3 está aprobada; no iniciar controladores REST ni frontend hasta autorización expresa.

- Añadir servicios de acceso, eventos, participantes, fotos, votos, retos y administración sobre los DAO existentes.
- Aplicar control de usuario bloqueado/activo, anfitrión, revelado, cuota, permisos de voto y límites de edición; no filtrar imágenes ni rutas antes del revelado.
- Compartir conexión/transacción para operaciones multi-DAO; borrar archivos tras commit y limpiar archivos recién escritos si falla su inserción.
- Probar con Mockito las reglas solicitadas, incluyendo cuota max_fotos+1, 403 de foto propia/no revelada, rutas ocultas, votos, validación de cuotas, códigos, expulsión y login; no hacer pruebas de concurrencia con conexiones reales.
- Ejecutar ` .\mvnw.cmd -B test`, registrar prompt/decisiones/resultados en `AI_WORKFLOW.md` y crear un commit al cerrar fase 4.

### ✓ Step 8: Fase 5 — controladores REST, sesiones y filtros
Implementar el alcance REST autorizado, con errores JSON uniformes y pruebas de controladores. No iniciar frontend ni añadir ZIP, CSV, recuperación de contraseña, avatar o avisos.

- Configurar Jackson, el ciclo de vida de servicios y el pool, multipart, cookie de sesión `HttpOnly`/`SameSite=Strict`, filtro de sesión y filtro de rol `ADMIN`.
- Implementar endpoints REST apoyados en servicios existentes; los bytes de fotos solo se sirven mediante `/api/photos/{id}/content`, después de comprobar el revelado también para autor y admin.
- Probar 401 sin sesión, 403 sin rol ADMIN, 403 de contenido no revelado, 409 de cuota y 400 de entrada inválida.
- Ejecutar ` .\mvnw.cmd -B test`, actualizar `AI_WORKFLOW.md` y hacer un commit separado para la fase 5.

### ✓ Step 9: Commit separado de archivos de despliegue existentes
Incorporar sin modificar contenido los archivos de la arquitecta solicitados, en un commit distinto al de fase 5.

- Revisar y añadir únicamente `docker-compose.yml`, `.env.example` y `.gitignore`; excluir siempre `.env`.
- Validar el conjunto staged y crear un commit descriptivo con Junie como coautor.

### ✓ Step 10: Fase 6 — frontend de usuario A–D
Crear la interfaz de usuario responsive conectada a la API de fase 5, sin iniciar la fase 7.

- Revisar los contratos REST y los recursos web existentes que se necesiten para implementar la interfaz.
- Implementar acceso, inicio/eventos, cámara/revelado y perfil siguiendo los wireframes y la paleta aprobada.
- Usar `fetch`, estados de carga, error y vacío; mostrar como «Próximamente» las funciones excluidas.
- Capturar mediante `getUserMedia` y `canvas`, sin galería ni vista previa; no solicitar contenido antes del revelado y ofrecer QR si no hay cámara.
- Ejecutar ` .\mvnw.cmd -B test`, actualizar `AI_WORKFLOW.md` y crear un commit independiente de fase 6.