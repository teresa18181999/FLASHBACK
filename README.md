# Flashback

**Vívelo ahora. Revélalo después.**

Flashback es una aplicación web para compartir eventos mediante carretes fotográficos: los participantes capturan sus momentos y las fotos se revelan conjuntamente en la fecha acordada. Está construida con Java 21, Jakarta Servlet, MySQL y una interfaz adaptable a móvil, iPad y ordenador.

## Funcionalidades

- Registro, inicio de sesión, perfil con foto JPG/PNG de hasta 2 MiB y preferencias de privacidad.
- Creación y gestión de eventos, invitaciones por código o QR, participantes y retos.
- Captura con límite de disparos, revelado programado, galería, votación y resultados.
- Fotos ganadoras de los eventos revelados en los que participas: se muestran todos los empates y la portada usa la foto más antigua, o la de menor identificador si coinciden las fechas. El perfil cuenta solo las propias.
- Reportes de fotos y panel de administración para usuarios, eventos y moderación.
- Navegación con historial del navegador y acceso a imágenes protegido hasta el revelado.

### Manual breve de uso

1. Abre [Flashback](http://localhost:8080) y regístrate o inicia sesión con la cuenta de prueba `teresa@gmail.com` y contraseña `Flashback2026`.
2. En Inicio, pulsa **Crear evento**, completa sus datos, incluidos el inicio, el revelado y el límite de fotos, y guárdalo.
3. Abre el evento y pulsa **Invitar personas** para compartir su código o QR.
4. Con otra cuenta, pulsa **Unirme** en Inicio e introduce el código o escanea el QR. Los códigos de ejemplo son `LISBOA1` y `LUCIA24`.
5. Durante el evento, abre su cámara, concede permiso al navegador y haz fotos hasta el límite de disparos. La cámara requiere HTTPS o `localhost`; las fotos permanecen ocultas hasta el revelado.
6. Cuando llegue el revelado, abre el evento y pulsa **Ver el carrete revelado**. Puedes votar una foto y consultar los resultados, o reportar una foto desde el carrete.
7. Para moderar, cierra sesión e inicia sesión como `admin@flashback.app` con contraseña `Flashback2026`. En **Reportes** del panel de administración puedes revisar los pendientes, retirar fotos reveladas, ignorar reportes o bloquear a sus autores.

### Referencias visuales

Los diseños de referencia están versionados en `WIREFRAMES Y PAUTAS`, con variantes para PC, iPad y móvil. Copias de los diseños de PC:

- [Login y bienvenida](docs/wireframes/A%20%C2%B7%20Acceso%20y%20bienvenida.png)
- [Inicio y eventos](docs/wireframes/B%20%C2%B7%20Inicio%20y%20eventos.png)
- [Cámara y evento revelado](docs/wireframes/C%20%C2%B7%20C%C3%A1mara%20y%20revelado.png)
- [Panel de administración](docs/wireframes/E%20%C2%B7%20Administraci%C3%B3n.png)

## Modelo de datos

El esquema y los datos iniciales están en `db/init.sql`. Las relaciones de fotos y votos con participantes y retos incluyen claves compuestas que garantizan su pertenencia al evento.

```mermaid
erDiagram
    USUARIOS ||--o{ EVENTOS : organiza
    TIPOS_EVENTO ||--o{ EVENTOS : clasifica
    USUARIOS ||--o{ PARTICIPANTES : participa
    EVENTOS ||--o{ PARTICIPANTES : incluye
    EVENTOS ||--o{ RETOS : contiene
    PARTICIPANTES ||--o{ FOTOS : captura
    RETOS o|--o{ FOTOS : asocia
    PARTICIPANTES ||--o| VOTOS : emite
    FOTOS ||--o{ VOTOS : recibe
    USUARIOS ||--o{ REPORTES : presenta
    FOTOS ||--o{ REPORTES : recibe
```

## Arquitectura

```text
Navegador → Controlador (Servlet/API) → Servicio → DAO JDBC → MySQL
                            ↕ DTOs          ↕ modelos
```

El controlador gestiona HTTP, sesión y respuestas JSON; los servicios aplican reglas y transacciones; los DAO acceden a MySQL mediante JDBC y HikariCP. El DAO devuelve modelos internos al servicio, que los convierte en DTO para el controlador y la vista; las entidades no se exponen en la API. Las respuestas también pueden contener valores simples y mensajes de error. Las fotos se almacenan fuera del directorio web mediante `storage`.

## Estructura

```text
db/init.sql                         Esquema y datos de prueba
src/main/java/com/flashback/
  config/ controller/ filter/       Configuración, API y seguridad
  service/ dao/ model/ dto/         Negocio, persistencia y datos
  exception/ storage/               Errores y almacenamiento privado
src/main/webapp/                    HTML, CSS y JavaScript
src/main/resources/seed-photos/     Imágenes de ejemplo
src/test/java/                      Pruebas JUnit
src/test/js/                        Pruebas JavaScript
Dockerfile, docker-compose.yml      Despliegue
AI_WORKFLOW.md                      Bitácora de trabajo con IA
```

## API principal

La base es `/api`; salvo autenticación y recursos públicos, las operaciones requieren sesión y se autorizan según el rol y la participación. Los errores se devuelven en JSON.

| Método | Ruta | Uso |
|---|---|---|
| POST | `/api/auth/register`, `/api/auth/login`, `/api/auth/logout` | Registro y sesión |
| GET | `/api/auth/session`, `/api/me`, `/api/me/stats` | Sesión, perfil y estadísticas |
| GET | `/api/me/winning-photos` | Fotos más votadas de eventos revelados con participación activa, respetando la privacidad del autor |
| PATCH, DELETE | `/api/me` | Editar o eliminar cuenta |
| POST, GET | `/api/me/avatar`, `/api/users/{id}/avatar` | Subir foto de perfil y consultar su contenido con sesión |
| GET | `/api/event-types`, `/api/events` | Tipos y eventos propios; filtro `state` |
| POST | `/api/events`, `/api/events/join` | Crear evento o unirse por código |
| GET, PATCH, DELETE | `/api/events/{id}` | Consultar, editar o eliminar evento |
| GET | `/api/events/{id}/invitation`, `/participants`, `/challenges` | Invitación, participantes y retos del evento |
| POST | `/api/events/{id}/challenges`, `/photos`, `/votes` | Crear reto, subir foto o votar |
| GET | `/api/events/{id}/shots`, `/photos`, `/results` | Disparos, fotos reveladas y resultados |
| GET | `/api/photos/{id}/content` | Contenido autorizado de una foto |
| GET | `/api/admin/stats`, `/api/admin/events`, `/api/admin/users`, `/api/admin/reports` | Consultas de administración |
| PATCH | `/api/admin/users/{id}/status`, `/api/admin/reports/{id}` | Bloquear o desbloquear usuarios; resolver reportes |
| DELETE | `/api/admin/users/{id}`, `/api/admin/photos/{id}` | Eliminar usuario o retirar foto reportada |

En las rutas abreviadas de eventos, `/participants`, `/challenges`, `/photos` y similares se añaden a `/api/events/{id}`. Las rutas administrativas requieren rol `ADMIN`.

## Despliegue con Docker

```mermaid
flowchart LR
    U[Navegador] -->|8080| APP[app: Tomcat 10 + Java 21]
    U -->|8081| ADM[adminer]
    APP --- FRONT[Red frontend]
    ADM --- FRONT
    APP --- BACK[Red backend interna]
    ADM --- BACK
    BACK --- DB[(db: MySQL 8.4)]
    DB --- V1[(db_data)]
    APP --- V2[(uploads_data)]
```

El `Dockerfile` multietapa compila el WAR y ejecuta las pruebas con Maven y Java 21; después lo despliega como `ROOT.war` en Tomcat 10. MySQL inicializa `db/init.sql` al crear el volumen y utiliza un `healthcheck`; aplicación y Adminer esperan mediante `depends_on` con `service_healthy`. La base solo pertenece a `backend`, red interna sin puerto publicado; no es accesible directamente desde fuera de Docker. La aplicación y Adminer están en `backend` y `frontend`. Los volúmenes `db_data` y `uploads_data` conservan respectivamente la base y las fotos.

### Puesta en marcha

1. Instala y arranca Docker Desktop. Copia la configuración de ejemplo:

   ```bash
   cp .env.example .env
   ```

   En Windows: `copy .env.example .env`.
2. Edita `.env` y sustituye las contraseñas de ejemplo:

   | Variable | Descripción |
   |---|---|
   | `DB_HOST` | Host de MySQL en Docker: `db` |
   | `DB_PORT` | Puerto interno de MySQL: `3306` |
   | `DB_NAME` | Nombre de la base de datos |
   | `DB_USER`, `DB_PASSWORD` | Credenciales de la aplicación |
   | `DB_ROOT_PASSWORD` | Contraseña de root de MySQL |
   | `UPLOADS_DIR` | Directorio de fotos: `/data/uploads` para usar el volumen configurado |

3. Construye y arranca los servicios; comprueba su estado:

   ```bash
   docker compose up --build -d
   docker compose ps
   ```

### Puertos y datos de prueba

| Servicio | Dirección |
|---|---|
| Flashback | http://localhost:8080 |
| Adminer | http://localhost:8081; servidor `db` |

Las cuentas de prueba `teresa@gmail.com` (usuaria) y `admin@flashback.app` (administración) usan la contraseña **`Flashback2026`**. Los códigos de ejemplo son `LISBOA1` (en curso) y `LUCIA24` (revelado). Son datos destinados únicamente al desarrollo local.

### Persistencia

`docker compose down` seguido de `docker compose up -d` conserva los volúmenes. `docker compose down -v` elimina **tanto la base como las fotos**; al volver a arrancar se inicializa de nuevo la base. Haz copia de seguridad antes de borrar los volúmenes.

En una base existente, aplica una sola vez `db/migracion_avatar.sql` a la base configurada antes de iniciar la nueva versión. El script de inicialización no se ejecuta de nuevo sobre un volumen existente; no es necesario borrar los volúmenes.

## Pruebas

Con JDK 21 o compatible y conexión a Internet para descargar Maven y dependencias la primera vez:

```powershell
.\mvnw.cmd -B test
```

En Unix: `./mvnw -B test`. El Maven Wrapper fija Maven 3.9.9; no sustituye al JDK. La configuración de producción se obtiene de variables de entorno; las URL y credenciales locales de las pruebas DAO y de integración del controlador corresponden a H2 en memoria, no a credenciales de producción. La prueba `MySqlUtf8IntegrationTest.pooledConnectionPersistsAndReadsUnicode` utiliza MySQL real y se omite salvo que `MYSQL_UTF8_TEST=true`, además de requerir la configuración externa de la base. Con Node.js, las pruebas JavaScript se ejecutan con `node --test src/test/js/navigation.test.cjs src/test/js/join-guard.test.cjs src/test/js/participant-activity.test.cjs`.

## Líneas futuras

- Descarga de fotografías en ZIP.
- Avisos de revelado.
- Recuperación de contraseña.
- Exportación CSV.
