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
