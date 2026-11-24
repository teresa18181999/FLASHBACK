# Flashback

Aplicación Java 21 en formato WAR para Tomcat 10. El repositorio incluye Maven Wrapper para ejecutar la compilación y las pruebas sin instalar Maven globalmente.

## Requisitos

- JDK 21 (incluidos `java` y `javac`) disponible en `PATH` o configurado mediante `JAVA_HOME`.
- Conexión a Internet la primera vez que se use el Wrapper, para descargar Maven 3.9.9 y las dependencias.

## Pruebas

En Windows, desde la raíz del proyecto, ejecuta:

```powershell
.\mvnw.cmd -B test
```

El Wrapper usa Apache Maven 3.9.9, fijado en `.mvn/wrapper/maven-wrapper.properties`; Maven se almacena en la caché del usuario, no dentro del repositorio. Continúa siendo necesario un JDK 21: el Wrapper sustituye la instalación de Maven, no la del JDK.

En sistemas Unix, el equivalente es `./mvnw -B test`.

## Configuración de la aplicación

La aplicación requiere las variables de entorno `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` y `UPLOADS_DIR`. El despliegue en contenedor y sus archivos de configuración son responsabilidad de quien realiza el despliegue.
