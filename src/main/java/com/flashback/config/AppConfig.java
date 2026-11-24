package com.flashback.config;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

public final class AppConfig {
    private final String dbHost;
    private final int dbPort;
    private final String dbName;
    private final String dbUser;
    private final String dbPassword;
    private final Path uploadsDirectory;

    private AppConfig(
            String dbHost,
            int dbPort,
            String dbName,
            String dbUser,
            String dbPassword,
            Path uploadsDirectory
    ) {
        this.dbHost = dbHost;
        this.dbPort = dbPort;
        this.dbName = dbName;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
        this.uploadsDirectory = uploadsDirectory;
    }

    public static AppConfig fromEnvironment() {
        return fromEnvironment(System.getenv());
    }

    public static AppConfig fromEnvironment(Map<String, String> environment) {
        Objects.requireNonNull(environment, "environment");

        String dbHost = required(environment, "DB_HOST");
        int dbPort = parsePort(required(environment, "DB_PORT"));
        String dbName = required(environment, "DB_NAME");
        if (!dbName.matches("[A-Za-z0-9_]{1,64}")) {
            throw new IllegalStateException("DB_NAME debe ser un identificador MySQL de 1 a 64 caracteres.");
        }

        String dbUser = required(environment, "DB_USER");
        String dbPassword = requiredPassword(environment);
        Path uploadsDirectory = Path.of(required(environment, "UPLOADS_DIR"))
                .toAbsolutePath()
                .normalize();

        return new AppConfig(dbHost, dbPort, dbName, dbUser, dbPassword, uploadsDirectory);
    }

    public String getDbHost() {
        return dbHost;
    }

    public int getDbPort() {
        return dbPort;
    }

    public String getDbName() {
        return dbName;
    }

    public String getDbUser() {
        return dbUser;
    }

    public String getDbPassword() {
        return dbPassword;
    }

    public Path getUploadsDirectory() {
        return uploadsDirectory;
    }

    private static String required(Map<String, String> environment, String name) {
        String value = environment.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Falta la variable de entorno obligatoria " + name + ".");
        }
        return value.trim();
    }

    private static String requiredPassword(Map<String, String> environment) {
        String value = environment.get("DB_PASSWORD");
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Falta la variable de entorno obligatoria DB_PASSWORD.");
        }
        return value;
    }

    private static int parsePort(String value) {
        final int port;
        try {
            port = Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalStateException("DB_PORT debe ser un entero entre 1 y 65535.", exception);
        }

        if (port < 1 || port > 65535) {
            throw new IllegalStateException("DB_PORT debe ser un entero entre 1 y 65535.");
        }
        return port;
    }
}
