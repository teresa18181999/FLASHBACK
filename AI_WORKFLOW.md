# Registro de trabajo de IA — Flashback

## Fase 1 — Análisis y diseño

### Prompts y aclaraciones recibidos
- Prompt inicial: actuar como desarrollador Java senior; revisar el PDF y los wireframes; proponer estructura, E/R, API y cobertura de rúbrica; no escribir código ni avanzar sin aprobación.
- Aclaración sobre archivos: se eligió el borrado inmediato después de confirmar el cambio en BD, aceptando que un fallo de disco puede dejar archivos huérfanos.
- Autorización posterior: «implement according to the plan»; se interpreta como autorización para comenzar la fase 2, manteniendo la aprobación por fases y sin iniciar la fase 3.

### Decisiones tomadas
- La regla de no revelar fotos prevalece sobre la opción de galería del wireframe; la web no puede probar criptográficamente que un cliente manipulado usó la cámara.
- La expulsión conserva la participación como prohibición de reingreso, elimina las fotos del participante y requiere confirmación en interfaz.
- Se adoptó la estrategia de borrado de archivos inmediata post-commit y se documentó su limitación de atomicidad entre BD y disco.
- La fase 1 entregó la arquitectura, el modelo E/R, el contrato REST, las reglas de ciclo de vida, la revisión de rúbrica y las responsabilidades externas.

### Correcciones de la arquitecta
- No se recibieron correcciones de contenido; la elección de borrado inmediato se registró como decisión explícita.

## Fase 2 — Base de datos y pool

### Prompt recibido
- «implement according to the plan».

### Decisiones tomadas
- Se implementa solamente el esquema, la configuración Maven mínima y el pool; las fases de modelo/DAO, servicios y REST quedan pendientes de autorización.
- Se usan MySQL Connector/J 9.7.0, compatible con MySQL Server 8.0 o posterior, y HikariCP 7.1.0.
- Las seis variables de entorno son obligatorias; las credenciales y el directorio de fotos no tienen valores por defecto.
- El script asume que el esquema objetivo ya está seleccionado por el despliegue; no crea una base con nombre hardcodeado ni incluye Docker.
- Los datos de prueba almacenan hashes BCrypt, nunca contraseñas en claro; los archivos de fotos no se simulan con rutas inexistentes.

### Correcciones de la arquitecta
- Ninguna recibida hasta el cierre de esta fase.

## Corrección de semillas de fase 2

### Prompt recibido
- Revisión aprobada del esquema y solicitud de sustituir las cuentas y datos de prueba por los usuarios y eventos que aparecen en los wireframes.
- Solicitud de agregar imágenes genéricas, copiarlas a `UPLOADS_DIR` al iniciar si faltan, probar los hashes con BCrypt, registrar esta corrección y hacer commit antes de iniciar la fase 3.

### Decisiones tomadas
- Se conservaron las tablas y restricciones aprobadas. Las cinco cuentas de prueba son Teresa Pedrero, Lucía García, Javi Pérez, Nora Sánchez y `admin@flashback.app`; en la primera corrección de semillas compartían `password`, sustituida después por `Flashback2026` a petición de la arquitecta.
- `Escapada a Lisboa` tiene cuatro participantes, cinco fotos ocultas y cuotas coherentes. `Cumple de Lucía` tiene los mismos cuatro participantes, ocho fotos, cuatro votos con tres para la foto de «El brindis» de Lucía y un reporte `PENDIENTE`; las cuotas coinciden con las fotos insertadas.
- Se agregaron 13 ilustraciones SVG genéricas bajo `src/main/resources/seed-photos/`. El listener Servlet copia solo los recursos ausentes a `UPLOADS_DIR/seed-photos` y conserva cualquier archivo existente.
- Se añadieron pruebas para validar la contraseña común contra cada hash del SQL, comprobar que todas las rutas sembradas existen tras la copia idempotente y que Tomcat registra el listener.

### Verificación
- No se pudieron ejecutar Maven tests desde el terminal: `mvn -B test` falló porque `mvn` no está disponible en `PATH`, y tampoco están disponibles `java` ni `mvn` como comandos del sistema.
- La compilación previa del IDE corresponde a la fase 2 anterior y no verifica estos cambios. La comprobación automatizada de esta corrección queda pendiente de un entorno con JDK 21 y Maven.

### Correcciones de la arquitecta
- Aprobó el esquema de fase 2 y pidió ajustar sus semillas a los wireframes; autorizó iniciar la fase 3 después del commit de esta corrección.

## Fase 3 — Modelo, DTO y DAO

### Prompt recibido
- Autorización explícita de la arquitecta para comenzar la fase 3 después de cerrar la corrección de semillas de fase 2.

### Decisiones tomadas
- Se modelaron las ocho tablas con records internos, enums para roles/estados y claves compuestas para participantes y votos.
- Los DTO no incluyen hashes de contraseña ni rutas privadas de fotos, y no dependen de tipos de modelo internos.
- Los contratos CRUD usan `Optional`, listas y claves generadas; los DAO JDBC reciben una `Connection` prestada, cierran `PreparedStatement`/`ResultSet` pero no la conexión, para permitir transacciones compartidas por el servicio.
- Las sentencias SQL son fijas y parametrizadas; los errores SQL se convierten en excepciones de acceso a datos y duplicados. H2 se usa solo en pruebas mediante un esquema compatible con el subconjunto requerido.
- Se añadieron pruebas H2 para CRUD, claves duplicadas, relaciones/FK, inexistentes, rollback multitabla y la conexión prestada.

### Verificación
- Durante la implementación inicial se intentó `mvn -B test`, pero Maven y Java no estaban disponibles en `PATH`.
- Con Maven Wrapper y JDK 24, compilando con destino Java 21, la primera ejecución completa tuvo 10 pruebas aprobadas y 1 fallida: el hash BCrypt del SQL no correspondía a la contraseña documentada `password`.
- Se generó un hash con `jbcrypt 0.4` (coste 10) y se reemplazó el valor en las cinco cuentas. La ejecución posterior de `.\mvnw.cmd -B test` terminó correctamente: 11 pruebas, 0 fallos, 0 errores y 0 omitidas.
- En ese momento quedaba pendiente validar con JDK 21; posteriormente la arquitecta aceptó la validación con JDK 24 y destino Java 21, y confirmó que ejecutará la prueba con JDK 21 en Docker.

### Correcciones de la arquitecta
- No se recibieron correcciones de código de fase 3 durante esta implementación.

## Cierre de fase 3 — contraseña de prueba y cobertura DAO

### Prompt recibido
- La arquitecta aprobó cerrar la validación con JDK 24 compilando para Java 21 y realizará por su cuenta una comprobación adicional con JDK 21 en Docker.
- Solicitó cambiar la contraseña común de las cinco cuentas a `Flashback2026`, regenerar y probar el hash BCrypt, ampliar las pruebas CRUD/límite de cada DAO, ejecutar `.\mvnw.cmd -B test`, registrar el resultado y hacer commit sin iniciar la fase 4.

### Decisiones tomadas
- Se generó un hash BCrypt de coste 10 para `Flashback2026` y se aplicó a las cinco semillas de `db/init.sql`. `SeedPasswordsTest` comprueba cada hash real y verifica que la contraseña tenga al menos ocho caracteres, una mayúscula y un número.
- Se amplió `JdbcDaoIntegrationTest` para los ocho DAO: crear, leer, actualizar cuando aplica, borrar, registros inexistentes, duplicados donde hay unicidad y referencias foráneas inválidas donde existen. Los retos permiten descripciones repetidas según el esquema aprobado.
- Una transacción de prueba inserta datos en las ocho tablas y confirma que `rollback()` los revierte sin que los DAO cierren la conexión prestada.
- No se implementaron servicios ni controladores REST; la fase 4 permanece pendiente de autorización.

### Verificación
- La ejecución focalizada encontró 9 pruebas DAO aprobadas; la verificación BCrypt falló inicialmente contra el hash antiguo, confirmando que el test detectaba la discrepancia.
- `.\mvnw.cmd -B test` con JDK 24 y destino Java 21 finalizó correctamente: 16 pruebas, 0 fallos, 0 errores y 0 omitidas.
- La validación adicional con JDK 21 en Docker queda a cargo de la arquitecta y no bloquea el cierre autorizado de esta fase.

### Correcciones de la arquitecta
- Aceptó explícitamente JDK 24 con destino Java 21 para cerrar la fase 3 y reservó la prueba con JDK 21 para su entorno Docker.
- Solicitó `Flashback2026` para las cinco cuentas y cobertura DAO ampliada; no autorizó comenzar la fase 4.

## Cierre de fase 4 — servicios y reglas de negocio

### Prompt recibido
- La arquitecta aprobó la fase 3 y solicitó implementar servicios con reglas de negocio, transacciones y pruebas Mockito para cuotas, revelado, votos, eventos, invitaciones, expulsión y acceso.
- Excluyó pruebas de concurrencia con conexiones reales y solicitó ejecutar `.\mvnw.cmd -B test`, registrar el resultado y hacer commit sin comenzar la fase 5.

### Decisiones y verificación
- `AuthService` aplica BCrypt, validación de registro, bloqueo de cuentas, comprobación de contraseña y preferencias. `EventService`, `PhotoService`, `VoteService`, `ChallengeService` y `AdminService` implementan las reglas de eventos, participantes, fotos, retos, votos y moderación.
- `JdbcTransactionManager` crea todos los DAO sobre una misma conexión y confirma o revierte la transacción. Los archivos se borran tras el commit; si falla el alta de una foto, se intenta borrar el archivo nuevo como compensación.
- Las cuotas y el cambio de `max_fotos` usan bloqueos de filas; una cuota consumida no se recupera al borrar una foto. Las invitaciones expulsadas no permiten reingreso, y se traducen duplicados de unión/voto a `409`.
- Antes del revelado, el DTO de disparos expone solo conteos y números; el contenido y las rutas quedan en almacenamiento privado. La subida acepta JPEG/PNG decodificables, con límites de 10 MiB y 24 MP; SVG solo se lee desde los recursos sembrados.
- `ServiceBusinessRulesTest`, `JdbcTransactionManagerTest` y `PrivatePhotoStorageTest` cubren reglas solicitadas, rollback/commit, compensación de archivos, formatos inválidos y traversal. No se hicieron pruebas de concurrencia con conexiones reales, según lo acordado.
- `.\mvnw.cmd -B test` con JDK 24 y destino Java 21: 38 pruebas aprobadas, 0 fallos, 0 errores y 0 omitidas. El log muestra un warning de auto-attach y un error de apertura del JAR de agente Byte Buddy local, pero Maven termina con éxito.
- No se implementaron controladores REST ni frontend; la fase 5 no se inició. La validación adicional con JDK 21 en Docker queda a cargo de la arquitecta.

### Correcciones de la arquitecta
- Aprobó la fase 3 y solicitó implementar fase 4 con los casos límite enumerados; excluyó expresamente pruebas de concurrencia con conexiones reales y no autorizó empezar la fase 5.

## Maven Wrapper

### Prompt recibido
- Solicitud de agregar Maven Wrapper porque Maven no está instalado en Windows; usar siempre `.\mvnw.cmd -B test` para las pruebas y documentar el cambio aquí y en `README.md`.

### Decisiones tomadas
- Se añadieron los scripts oficiales Maven Wrapper 3.3.4 (`mvnw` y `mvnw.cmd`) en modalidad `only-script`, con Maven 3.9.9 fijado en `.mvn/wrapper/maven-wrapper.properties`.
- Las pruebas en Windows se ejecutarán con `.\mvnw.cmd -B test`; el Wrapper descarga Maven y sus dependencias al ejecutarse por primera vez. Sigue siendo necesario un JDK 21 y acceso a Internet.

### Verificación
- Se intentó `.\mvnw.cmd -B test`; el Wrapper llegó al lanzador de Maven, pero terminó con código 1 antes de ejecutar pruebas porque `JAVA_HOME` está vacío y `java` no está disponible en `PATH`. La ejecución correcta de las pruebas queda pendiente de un JDK 21 utilizable.

## Fase 5 — API REST, sesión y autorización

### Prompt recibido
- La arquitecta aprobó la fase 4 y solicitó implementar controladores Servlet REST con Jackson, validación, errores JSON `{code, message}`, registro/login/logout con BCrypt y sesión renovada, cookie `HttpOnly` y `SameSite=Strict`, filtro de sesión que invalida cuentas bloqueadas y filtro de rol `ADMIN`.
- Solicitó que la captura multipart devuelva únicamente número de disparo y fotos restantes, que el único endpoint de contenido sea `/api/photos/{id}/content` y que responda `403` antes del revelado incluso al autor o administrador.
- Excluyó expresamente ZIP, CSV, recuperación de contraseña, avatar y avisos; pidió tests HTTP para 401, 403, 409 y 400, ejecutar `.\mvnw.cmd -B test`, documentar y hacer commit de fase 5, seguido de un commit aparte para `docker-compose.yml`, `.env.example` y `.gitignore`, sin incluir `.env`.

### Decisiones tomadas
- El listener inicializa y cierra pool/servicios; `web.xml` declara `HttpOnly`, filtros y sesión, mientras `META-INF/context.xml` establece `SameSite=Strict`. No se añade token CSRF, según la solicitud.
- Las respuestas de error contienen solo `code` y `message`; identificadores se validan en rutas y cuerpos. Las fechas `LocalDateTime` se serializan como ISO 8601 UTC y las entradas con offset se convierten a UTC.
- La captura exige multipart `image`, firma JPEG/PNG y decodificación correcta, con límite de 10 MiB y 24 MP; la respuesta tiene solo `shotNumber` y `remainingPhotos`. Solo `/api/photos/{id}/content` devuelve bytes; el servicio verifica revelado antes de leer el archivo para todos los roles.
- Endpoints incluidos: `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/auth/session`; `GET/PATCH/DELETE /api/me`, `PUT /api/me/password`, `GET /api/me/stats`, `GET /api/me/winning-photos`, `GET/PATCH /api/me/preferences`; `GET /api/event-types`, `GET/POST /api/events`, `POST /api/events/join`, `GET/PATCH/DELETE /api/events/{eventId}`, `GET /api/events/{eventId}/invitation`, `GET /api/events/{eventId}/participants`, `DELETE /api/events/{eventId}/participants/{userId}`, `GET/POST /api/events/{eventId}/challenges`, `PATCH/DELETE /api/events/{eventId}/challenges/{challengeId}`, `GET /api/events/{eventId}/shots`, `GET/POST /api/events/{eventId}/photos`, `POST /api/events/{eventId}/votes`, `GET /api/events/{eventId}/results`, `GET/DELETE /api/photos/{photoId}`, `GET /api/photos/{photoId}/content`, `POST /api/photos/{photoId}/reports`; administración: `GET /api/admin/stats`, `GET /api/admin/events`, `GET /api/admin/users`, `GET/DELETE /api/admin/users/{userId}`, `PATCH /api/admin/users/{userId}/status`, `GET /api/admin/reports`, `PATCH /api/admin/reports/{reportId}` y `DELETE /api/admin/photos/{photoId}`.
- No se añadieron endpoints de ZIP, CSV, recuperación de contraseña, avatar ni avisos. Se deja intacto el contenido de los archivos de despliegue y se excluye `.env` de ambos commits.

### Verificación
- `ApiControllerTest` prueba 401 sin sesión, 403 sin rol ADMIN, 403 para foto propia y admin antes del revelado, 409 por cuota, 400 por entrada JSON e imagen inválida, respuesta reducida del disparo, renovación de sesión y cierre de sesión de usuario bloqueado.
- `.\mvnw.cmd -B test` con JDK 24 y destino Java 21: 49 pruebas aprobadas, 0 fallos, 0 errores y 0 omitidas. Maven compiló las 80 fuentes principales y 8 clases de prueba; aparece un warning/error local al intentar auto-adjuntar Byte Buddy, pero las pruebas finalizan correctamente.
- La inspección del IDE no resolvió Jackson en su classpath, aunque Maven Wrapper descargó la dependencia y compiló y ejecutó la suite correctamente; queda como discrepancia de sincronización del IDE, no como fallo de compilación Maven.

### Correcciones de la arquitecta
- Aprobó fase 4 y autorizó fase 5 con las exclusiones y condiciones de sesión, autorización, captura y revelado indicadas; solicitó además el commit separado de los tres archivos de despliegue y prohibió incluir `.env`.

## Fase 6 — frontend de usuario A–D

### Prompt recibido
- La arquitecta aprobó fase 5 y autorizó crear el frontend de usuario A–D en móvil, iPad y PC siguiendo los wireframes. Solicitó navegación inferior móvil, rail de iconos en iPad y barra lateral en PC, con la API REST de fase 5 mediante `fetch`.
- Para cámara pidió `getUserMedia` y captura en `canvas`, sin galería ni input de archivo, sin vista previa y con confirmación «Foto guardada · te quedan X»; antes del revelado, únicamente disparos enmascarados y números. Si no hay cámara, pidió la pantalla «Sin cámara» con QR para continuar en móvil.
- Solicitó paleta y fuentes especificadas, estados de carga/error/vacío, mostrar como «Próximamente» descarga de fotos, avatar, recuperación y avisos, ejecutar ` .\mvnw.cmd -B test`, documentar y crear commit; no iniciar fase 7.

### Decisiones tomadas
- El frontend vive en `src/main/webapp/index.html`, `assets/css/app.css` y `assets/js/app.js`; adapta navegación, formularios, eventos, cámara/revelado y perfil a los tres tamaños, con Poppins/Space Mono y colores acordados.
- Las llamadas API se construyen bajo el contexto actual del WAR, usan credenciales same-origin y manejan sesión/error JSON. Como el registro no inicia una sesión, el navegador ejecuta login después de registrar.
- La captura usa `getUserMedia`, `canvas.toBlob` y multipart `image`; se detienen los tracks al salir y no se conserva/renderiza una previsualización. Antes del revelado la interfaz usa exclusivamente `GET /events/{id}/shots`; las imágenes se solicitan por `/photos/{id}/content` solo tras el revelado indicado por el servidor.
- Se añadió lectura QR mediante `BarcodeDetector` cuando el navegador la soporta, además de entrada manual; el generador de QR `qrcodejs` se carga desde cdnjs y la pantalla conserva un enlace de invitación si el script no está disponible. Cámara y QR requieren HTTPS o `localhost` según el navegador.
- Las funciones expresamente excluidas aparecen como «Próximamente». No se implementó administración ni ninguna parte de fase 7.

### Verificación
- `node --check src/main/webapp/assets/js/app.js`: sintaxis correcta.
- ` .\mvnw.cmd -B test` con JDK 24 y destino Java 21: 49 pruebas aprobadas, 0 fallos, 0 errores y 0 omitidas. Maven mostró advertencias de acceso nativo/`Unsafe` y de auto-adjuntar Byte Buddy, sin afectar el resultado.
- La inspección del IDE no informó errores; dejó advertencias de tipado dinámico de JavaScript y de biblioteca QR remota. No se contó con una ejecución en navegador para comprobar visualmente la consola en los tres tamaños.

### Correcciones de la arquitecta
- Aprobó fase 5 y autorizó exclusivamente frontend de usuario A–D, con requisitos visuales, de cámara, privacidad y validación descritos; indicó que fase 7 debe esperar autorización expresa.

## Corrección manual del despliegue Docker

### Prompt y corrección de la arquitecta
- Solicitó un commit separado para sus archivos `Dockerfile`, `.dockerignore` y `docker-compose.yml`, sin modificar su contenido ni incluir `.env`; la fase 7 permanece pendiente de autorización.
- Corrigió manualmente el `Dockerfile` añadiendo `COPY db ./db`: dos tests leen `db/init.sql` y fallaban dentro del contenedor cuando ese directorio no se copiaba.

## Corrección visual de fase 6 — revisión de la arquitecta

### Prompt recibido
- La arquitecta probó el frontend en el navegador y detectó discrepancias con las referencias A–D de móvil, iPad y PC. Solicitó corregir bienvenida tras registro, inicio, cámara, navegación, perfil y pantallas B3–B9/C1–C6, actualizar este registro, ejecutar ` .\mvnw.cmd -B test` y hacer commit sin iniciar la fase 7.

### Decisiones y cambios
- Se rehízo la navegación del shell: en PC muestra logo de rayo SVG, cinco secciones, botón amarillo para crear y cuenta con cierre de sesión; en iPad conserva el rail estrecho y en móvil usa solo Inicio, Cámara y Perfil. Se eliminó la barra superior con eslogan, unirse y avatar.
- El registro inicia el recorrido A3–A5 con paginación y «Saltar», continúa a A6 con permisos únicamente de cámara y notificaciones y termina en B2; se guarda el progreso por cuenta en `localStorage` para no repetirlo después de completar. El login normal va a Inicio.
- Inicio ahora tiene saludo, «Mis eventos.», acciones Crear/Unirme, portadas genéricas con cuenta atrás, y vacío con dos polaroids y «Cómo funciona», sin banner, estadísticas ni emojis. Cámara abre el primer evento activo o muestra el estado vacío; la cuenta atrás, cuota y disparos se presentan con marcos polaroid y números, sin revelar imágenes ni rutas.
- Crear/editar, unirse, QR, invitación, edición de perfil, privacidad y cambio de contraseña son pantallas separadas; la confirmación de expulsión sigue siendo modal. El perfil agrupa estadísticas, «Mi cámara», «Preferencias» y cerrar sesión. Se conservaron las llamadas REST existentes y las funciones fuera de alcance siguen como «Próximamente».
- Las ilustraciones y tarjetas usan la paleta aprobada, Poppins/Space Mono, marcos crema y sellos naranjas; no se modificaron los wireframes ni se inició administración.

### Verificación
- `node --check src/main/webapp/assets/js/app.js`: correcto. IntelliJ no reportó errores en `app.js`; la inspección general señaló advertencias de análisis estático/datos dinámicos, no bloqueantes.
- ` .\mvnw.cmd -B test` con JDK 24 y destino Java 21: **49 tests aprobados, 0 fallos, 0 errores y 0 omitidos**. Se mantuvieron advertencias del entorno sobre Byte Buddy y acceso nativo, sin afectar la ejecución.
- No se ejecutó una nueva sesión de navegador ni se verificó la consola visualmente en 390×844, 834×1194 y 1280×832 en este entorno; la corrección se basa en la revisión reportada por la arquitecta, la inspección del frontend y las comprobaciones anteriores.

### Correcciones de la arquitecta
- La solicitud actual recoge los fallos observados durante su revisión visual: bienvenida ausente, Cámara reutilizando Mis eventos, barra superior y navegación incorrectas, y diferencias en Inicio y Perfil. La fase 7 sigue pendiente de autorización expresa.

## Corrección de estados de eventos — revisión de la arquitecta

### Prompt recibido
- La arquitecta detectó al probar en el navegador que un evento propio en curso no aparecía en el filtro «En curso» ni en Cámara; pidió unificar el intervalo con límites `[fecha_inicio, hora_revelado)`, validar `GET /api/events?state=active`, abrir el visor C1 y refrescar datos tras crear/unirse.
- También pidió que un filtro sin resultados no muestre el vacío de una cuenta sin eventos, añadir pruebas de los límites temporales, ejecutar ` .\mvnw.cmd -B test`, registrar el origen en esta bitácora y hacer commit sin iniciar la fase 7.

### Decisiones y cambios
- El estado autoritativo se representa en el DTO de evento y se calcula con el reloj UTC del servidor mediante `fecha_inicio <= ahora < hora_revelado`. `EventService.listMine` incluye solo participaciones `ACTIVO`, incluida la fila activa del anfitrión, y `GET /api/events?state=active` filtra por el mismo estado DTO.
- La interfaz consume `inProgress`/`revealed` del servidor en Inicio y filtros; las lecturas usan `cache: no-store`. Cámara obtiene la lista activa, permite seleccionar si hay varias y abre el visor al elegir un evento. Crear/unirse refresca la lista; si falla la lectura de Inicio no se presenta la lista anterior como actual.
- Mis eventos conserva el vacío «Tu carrete está vacío» únicamente cuando no hay ningún evento; para filtros sin resultados muestra mensajes específicos.
- Para desbloquear la compilación, el mapeo de eventos de `AdminService` usa su reloj inyectado; no se añadió funcionalidad administrativa ni se inició la fase 7.

### Verificación
- Se añadieron pruebas para instantes inmediatamente anteriores, exactos y posteriores al inicio/revelado, además de un test REST para evento activo, anfitrión activo y exclusión de participación expulsada.
- `node --check src/main/webapp/assets/js/app.js`: correcto. ` .\mvnw.cmd -B test`: **51 tests aprobados, 0 fallos, 0 errores y 0 omitidos**, compilando con destino Java 21.
- La salida incluye avisos del entorno de Mockito/Byte Buddy y de acceso nativo de Java, pero no afectan al resultado. No se repitió la validación visual en navegador; la corrección parte de los fallos reportados por la arquitecta.

### Correcciones de la arquitecta
- La arquitecta reportó los fallos de estado, Cámara, actualización tras crear/unirse y vacíos durante su prueba en navegador; la fase 7 debe esperar autorización expresa.

## Corrección de participantes y actividad — revisión de la arquitecta

### Prompt recibido
- La arquitecta detectó en el navegador que unirse no confirmaba el evento y que la lista mostraba participantes genéricos en lugar de nombres. Solicitó confirmación y navegación al evento, actividad reciente basada en `fecha_union`, aviso local de nuevas incorporaciones desde la última visita, nombres/iniciales y conteos `disparos_realizados/max_fotos`, además de conservar la expulsión del anfitrión.
- Las notificaciones se limitan a la aplicación abierta; no se añadieron correo ni push. La solicitud pide una prueba del listado, ` .\mvnw.cmd -B test`, registro y commit, sin iniciar fase 7.

### Decisiones y cambios
- `ParticipantDto` añade únicamente el nombre visible; `EventService` lo obtiene de `User.name`. No se serializan email, hash, bio ni ruta de fotos. El contador continúa siendo el número de disparos consumidos y el acceso a imágenes conserva las reglas de revelado existentes.
- Ambos flujos de unión muestran «¡Te has unido a <evento>!» y abren el evento inmediatamente. En el detalle y la invitación, cada participante muestra iniciales, nombre, `disparos_realizados/max_fotos` y la etiqueta inclusiva `Anfitriona/Anfitrión`; solo el anfitrión ve «Expulsar» para los demás.
- El detalle ordena las incorporaciones por `joinedAt` y muestra actividad reciente con antigüedad aproximada. Un aviso al abrir compara la lista activa con una instantánea por usuario/evento en `localStorage`; la primera visita establece baseline, no se avisa al propio usuario y el fallback en memoria evita errores si el almacenamiento está bloqueado.

### Verificación
- Añadido test REST para nombres, contador, fecha UTC y ausencia de email, hashes y rutas; añadidas tres pruebas Node para baseline, incorporaciones únicas, aislamiento por usuario/evento y fallback sin almacenamiento.
- `node --check` pasó para `app.js` y `participant-activity.js`; las tres pruebas Node pasaron. ` .\mvnw.cmd -B test` con JDK 24 y destino Java 21: **52 pruebas aprobadas, 0 fallos, 0 errores y 0 omitidas**.
- Mockito mostró el aviso del entorno sobre auto-attach de Byte Buddy y el JAR local del agente, sin afectar a la ejecución. No se repitió la validación visual en navegador; la corrección parte de los fallos reportados por la arquitecta.

### Correcciones de la arquitecta
- La arquitecta reportó la falta de confirmación al unirse y los nombres genéricos al probar en navegador; la fase 7 sigue pendiente de autorización expresa.

## Regresión de unión a eventos — revisión de la arquitecta

### Prompt recibido
- La arquitecta detectó en el navegador que una usuaria distinta a la anfitriona recibía «Ya participas en este evento» al introducir un código válido. Solicitó revisar la identidad de sesión en `POST /api/events/join`, comprobar que actividad/participantes no insertan duplicados, cubrir unión correcta, repetición y unión de anfitriona, ejecutar ` .\mvnw.cmd -B test`, actualizar esta bitácora y hacer commit.

### Diagnóstico y decisiones
- `AuthenticationFilter` resuelve el usuario a partir de `USER_ID_ATTRIBUTE` de la sesión y `ApiServlet` entrega ese `UserDto.id` a `EventService.join`. El servicio construye la clave `(eventId, userId)`, consulta la participación antes de insertar y la actividad de `EventService.participants` es de solo lectura; el anfitrión ya figura como participante al crear el evento.
- La prueba de integración inicial reprodujo una discrepancia posible en pestañas del mismo navegador: la interfaz podía mostrar la cuenta A mientras la cookie compartida autenticaba a B, y el endpoint aceptaba la operación como B (`200`). Se añadió `expectedUserId` como comprobación de consistencia, nunca como identidad de autorización: si no coincide con la sesión, la API responde `409 SESSION_CHANGED` antes de llamar al servicio. Los clientes anteriores que no envían ese campo mantienen compatibilidad y las operaciones siguen autorizándose únicamente con la sesión.
- En `app.js`, ambos caminos de unión (formulario y enlace/código de invitación) pasan por una guarda temporal por usuario y código; evita solicitudes simultáneas repetidas, libera la guarda si la petición falla y no oculta un intento posterior legítimo, que sigue recibiendo el `409 ALREADY_PARTICIPATING` del servidor. Se mantienen los DTO de participante con nombre y la actividad reciente sin cambios.

### Verificación
- La integración H2 atraviesa filtro, Servlet, servicio y DAO: una usuaria diferente se une con `200` y aparece en participantes; repetir da `409 ALREADY_PARTICIPATING` sin duplicar la fila; la anfitriona recibe `409`; una identidad visual distinta de la sesión obtiene `409 SESSION_CHANGED` y no crea participación. Antes del cambio, la última prueba falló al recibir `200`, confirmando que el guard de sesión cubre la discrepancia.
- ` .\mvnw.cmd -B test` con JDK 24 y destino Java 21: **56 tests aprobados, 0 fallos, 0 errores y 0 omitidos**. `node --check` pasó para `app.js`, `join-guard.js` y `participant-activity.js`; las 6 pruebas Node (3 de unión y 3 de actividad) pasaron.
- Mockito muestra el warning local de auto-attach y de JAR del agente Byte Buddy, además de warnings de Java/Guava, sin afectar a los resultados. El fallo fue detectado por la arquitecta durante su prueba en navegador; no se volvió a ejecutar el navegador y no se inició la fase 7.

### Correcciones de la arquitecta
- La arquitecta informó la regresión al probar en el navegador. La fase 7 sigue pendiente de autorización expresa.

## Corrección de navegación — revisión de la arquitecta

### Prompt recibido
- La arquitecta detectó personalmente en el navegador que Atrás y el gesto de volver conducían a una pantalla de error y que, al iniciar sesión o recargar, se abría Mis eventos en lugar de Inicio. Solicitó corregir el historial, conservar enlaces válidos e invitaciones, ejecutar las pruebas y hacer commit sin iniciar la fase 7.

### Decisiones y verificación
- La navegación usa la History API para las pantallas de la aplicación y sus botones de regreso; Inicio es la vista predeterminada y los enlaces a eventos se comprueban mediante la API. Se evitan también actualizaciones tardías de pantallas anteriores.
- Las pruebas de navegación simulan el historial y cubren regreso, avance, enlaces, acceso e invitaciones; antes de la corrección se observaron fallos de regresión. `node --test` ejecutó las tres suites JavaScript: 20 pruebas aprobadas; `node --check` de `app.js` pasó.
- ` .\mvnw.cmd -B test` con JDK 24 y destino Java 21: **56 pruebas aprobadas, 0 fallos, 0 errores y 0 omitidas**. El primer intento no arrancó por `JAVA_HOME`; se utilizó el JDK instalado. Persisten los avisos conocidos de Java y Mockito.
- No se ha repetido la comprobación visual en un navegador real. Las pantallas transitorias de edición, invitación y escáner no se restauran al recargar; el visor de cámara vuelve al evento y la bienvenida conserva sus pasos locales. La fase 7 no se ha iniciado.

## Corrección del inicio tras login — revisión de la arquitecta

### Diagnóstico y cambios
- La arquitecta detectó personalmente que, pese a la corrección anterior, el login seguía abriendo Mis eventos. En `app.js`, `enterAfterLogin` restauraba la ruta anterior también tras autenticar y al terminar la bienvenida; además, el progreso incompleto de bienvenida podía reabrirse indebidamente.
- El login normal y el final de la bienvenida llevan a Inicio, salvo invitaciones explícitas. La recarga solo restaura rutas propias de la entrada de historial de la pestaña; los eventos inaccesibles vuelven a Inicio. La bienvenida incompleta solo se reanuda en su entrada de registro correspondiente.
- La selección de vista por rol queda preparada para el futuro Panel ADMIN, con Inicio como alternativa hasta implementar la fase 7. El almacenamiento local conserva progreso de bienvenida y actividad, no una pantalla predeterminada.

### Verificación
- Las pruebas de regresión reprodujeron los fallos antes de corregirlos; las tres suites JavaScript finalizaron con 33 pruebas aprobadas.
- ` .\mvnw.cmd -B test` con JDK 24 y destino Java 21: 56 pruebas aprobadas, sin fallos, errores ni omisiones; persisten avisos conocidos de Java y Mockito.
- No se ha verificado en navegador real. Una pestaña duplicada puede copiar el estado de historial; no se ha iniciado la fase 7.

## Fase 7 — administración

### Prompt y cambios
- La arquitecta aprobó la fase 6 y solicitó el panel, usuarios, eventos y reportes en PC, iPad y móvil, sin iniciar la fase 8.
- El acceso y la navegación dependen del rol; ADMIN entra al panel y los intentos de acceso de usuarios normales vuelven a Inicio con aviso. Se conserva la History API.
- El panel muestra estadísticas, eventos recientes y reportes; usuarios dispone de búsqueda, filtros, paginación y confirmaciones; eventos muestra tipo, anfitrión, participantes y estado. Reportes permite retirar fotos, ignorar y bloquear al autor. CSV queda como «Próximamente».
- Los DTO administrativos añaden datos de eventos, autor y estado de revelado sin exponer rutas privadas. La interfaz no solicita fotos ocultas o retiradas; el servidor mantiene la protección de revelado y prohíbe el autobloqueo y la autoeliminación.

### Verificación
- ` .\mvnw.cmd -B test` con JDK 24 y destino Java 21: **63 pruebas aprobadas**, sin fallos, errores ni omisiones. Se mantienen los avisos conocidos de Java y Mockito.
- Las suites JavaScript finalizaron con **37 pruebas aprobadas**; la compilación del IDE fue correcta. No se verificó visualmente en navegador real ni se inició la fase 8.

## Correcciones de administración y UTF-8 — revisión de la arquitecta

### Prompt y cambios
- La arquitecta detectó personalmente en el navegador los fallos de navegación del panel, iconos, identificación del denunciante, tildes y etiqueta del anfitrión; solicitó corregirlos sin iniciar la fase 8.
- Las tarjetas, enlaces y eventos recientes abren sus destinos administrativos con historial; se añadieron filtro de eventos en curso, detalle de evento, iconos y contador de reportes. Los reportes muestran el nombre del denunciante y los participantes la etiqueta «ANFITRIÓN».
- El SQL inicial configura `utf8mb4`; el pool JDBC y la respuesta HTML especifican UTF-8, y JSON ya lo hacía. Las pruebas cubren la persistencia y lectura de caracteres acentuados y ñ.
- La inicialización no repara datos ya corruptos en volúmenes existentes. `docker compose down -v` no es imprescindible y elimina también fotos: antes debe hacerse copia de seguridad; alternativamente se pueden corregir o migrar los datos existentes.

### Verificación
- ` .\mvnw.cmd -B test` con JDK 24: 66 pruebas aprobadas, ninguna fallida y una prueba de integración MySQL omitida sin configuración externa. La prueba MySQL se ejecutó por separado contra MySQL 8.4 y pasó; también se comprobó el charset HTML en Tomcat.
- Las suites JavaScript aprobaron 40 pruebas y la compilación del IDE fue correcta. No se repitió la revisión visual en navegador; no se inició la fase 8.

## Fase 8 — documentación y revisión de entrega

### Prompt y decisiones
- La arquitecta aprobó la fase 7 y pidió un README profesional, revisión de los seis objetivos y entregables de la rúbrica, comprobación de esta bitácora, pruebas Maven y commit, sin cambios de código. Se le comunicaron las lagunas antes de corregirlas.
- La arquitecta aclaró que ella diseñó e implementó Docker y pidió redactar su documentación a partir de `Dockerfile`, `docker-compose.yml` y `.env.example`, sin modificarlos; se eliminó el `README-DOCKER.md` vacío a petición suya.
- El README describe arquitectura y modelo de datos, API, uso, despliegue, pruebas y funcionalidades futuras. La red Docker no está marcada como `internal`, y se advierte que `down -v` elimina también las fotos.
- Se revisaron los prompts, decisiones y correcciones de la arquitecta: `COPY db`, fallos en navegador, contraseña de prueba y alcance recortado ya constan en las entradas anteriores.

### Verificación
- ` .\mvnw.cmd -B test` con JDK 24 y destino Java 21: 66 pruebas aprobadas, ninguna fallida y una integración MySQL omitida sin configuración externa. Persisten avisos de Java y Mockito.
- La auditoría es estática: quedan pendientes la verificación visual y del despliegue, la publicación de un remoto y la entrega del ZIP. Los wireframes locales no están versionados.

## Mejora final — foto de perfil

### Prompt y decisiones
- La arquitecta solicitó como mejora final subir una foto de perfil desde la galería, sin alterar la regla de solo cámara para los eventos, y pidió una revisión final de los requisitos de entrega.
- Las imágenes JPG/PNG de hasta 2 MiB se almacenan en `UPLOADS_DIR` con nombre generado y se sirven mediante un endpoint autenticado. La interfaz conserva las iniciales cuando no hay imagen. `usuarios.avatar_ruta` guarda la ruta privada; las bases existentes requieren aplicar una vez `db/migracion_avatar.sql` sin borrar volúmenes.
- No se modificaron `Dockerfile`, `docker-compose.yml` ni `.env.example`. La revisión de la rúbrica no implica corregir sus carencias sin comunicación previa.

### Verificación
- ` .\mvnw.cmd -B test` con JDK 24: 70 pruebas aprobadas, ninguna fallida y una integración MySQL omitida sin configuración externa. Las 45 pruebas JavaScript pasaron y la compilación del IDE fue correcta.
- No se comprobó la mejora visualmente en un navegador ni se ejecutó la migración en una base existente.

## Revisión final de arquitectura y despliegue

- La arquitecta solicitó revisar la frontera de DTO, documentar la configuración de pruebas y sus cambios de redes Docker, incorporar copias de los wireframes y aclarar la prueba omitida.
- Los DAO devuelven modelos internos a los servicios, que los convierten en DTO para el controlador y la vista; las entidades no se exponen. La conversión de `ReportStatus` se trasladó del controlador al servicio, sin refactorizar los DAO; las respuestas también pueden contener valores simples y errores.
- La arquitecta diseñó y modificó Docker; a partir del contenido completo que facilitó se restauró, con su autorización, el `docker-compose.yml` que estaba truncado. La base está solo en `backend`, marcada interna y sin puerto publicado; app y Adminer también utilizan `frontend`.
- La arquitecta comprobó personalmente que `docker compose down` seguido de `docker compose up -d` conserva los datos y que `init.sql` carga los datos al crear el volumen. Estas comprobaciones son suyas, no una ejecución adicional de Junie.
- Los wireframes originales están versionados; se añadieron copias de PC a `docs/wireframes` y enlaces en el README. La integración MySQL UTF-8 se omite si `MYSQL_UTF8_TEST` no es `true`.
- ` .\mvnw.cmd -B test`: 72 pruebas aprobadas, ninguna fallida y una omitida; `docker compose config --quiet` validó la configuración. No se repitió el despliegue ni la comprobación de persistencia.

## Ganadoras de eventos y portadas

### Prompt y decisión
- La arquitecta solicitó mostrar las fotos más votadas de cada evento revelado en el que participa, sean propias o ajenas, y usarlas como portada de los eventos revelados.
- El servicio devuelve empates con votos, excluye fotos retiradas y respeta participación activa, revelado y privacidad del nombre. La interfaz cuenta solo las propias en el perfil y carga las portadas mediante una petición compartida, sin exponer imágenes de eventos en curso.

### Verificación
- ` .\mvnw.cmd -B test`: 82 pruebas aprobadas, sin fallos y una omitida (`MySqlUtf8IntegrationTest`, requiere configuración MySQL externa). Las 48 pruebas JavaScript pasaron.
- No se verificó visualmente en navegador real.

## Banners por tipo y desempate de ganadoras

### Prompt y decisión
- La arquitecta solicitó ilustraciones para los banners según el tipo de evento y un desempate por fecha de captura más antigua y, si coincide, por menor identificador. Las fotos empatadas siguen apareciendo y llevan un sello «EMPATE».
- La portada utiliza el mismo criterio determinista; las ilustraciones son internas a la interfaz, sin recursos externos.

### Verificación
- ` .\mvnw.cmd -B test`: 84 pruebas aprobadas, ninguna fallida y una omitida (`MySqlUtf8IntegrationTest`, requiere configuración MySQL externa). Las 50 pruebas JavaScript pasaron y la compilación fue correcta.
- No se verificaron visualmente los banners en un navegador real ni en los tres tamaños solicitados.
