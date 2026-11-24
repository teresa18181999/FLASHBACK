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
- Se conservaron las tablas y restricciones aprobadas. Las cinco cuentas de prueba son Teresa Pedrero, Lucía García, Javi Pérez, Nora Sánchez y `admin@flashback.app`; comparten la contraseña `password`, solo para desarrollo local, almacenada como BCrypt.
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
- JDK 21 no está instalado en este entorno; la validación requerida con esa versión sigue pendiente antes de cerrar la fase 3.

### Correcciones de la arquitecta
- No se recibieron correcciones de código de fase 3 durante esta implementación.

## Maven Wrapper

### Prompt recibido
- Solicitud de agregar Maven Wrapper porque Maven no está instalado en Windows; usar siempre `.\mvnw.cmd -B test` para las pruebas y documentar el cambio aquí y en `README.md`.

### Decisiones tomadas
- Se añadieron los scripts oficiales Maven Wrapper 3.3.4 (`mvnw` y `mvnw.cmd`) en modalidad `only-script`, con Maven 3.9.9 fijado en `.mvn/wrapper/maven-wrapper.properties`.
- Las pruebas en Windows se ejecutarán con `.\mvnw.cmd -B test`; el Wrapper descarga Maven y sus dependencias al ejecutarse por primera vez. Sigue siendo necesario un JDK 21 y acceso a Internet.

### Verificación
- Se intentó `.\mvnw.cmd -B test`; el Wrapper llegó al lanzador de Maven, pero terminó con código 1 antes de ejecutar pruebas porque `JAVA_HOME` está vacío y `java` no está disponible en `PATH`. La ejecución correcta de las pruebas queda pendiente de un JDK 21 utilizable.
