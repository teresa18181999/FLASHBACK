package com.flashback.config;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppConfigTest {
    @Test
    void loadsAllRequiredSettingsAndPreservesPasswordWhitespace() {
        Map<String, String> environment = validEnvironment();
        environment.put("DB_PASSWORD", " secret ");

        AppConfig config = AppConfig.fromEnvironment(environment);

        assertEquals("db.example.test", config.getDbHost());
        assertEquals(3307, config.getDbPort());
        assertEquals("flashback_test", config.getDbName());
        assertEquals("flashback_user", config.getDbUser());
        assertEquals(" secret ", config.getDbPassword());
        assertEquals(Path.of("C:\\flashback-uploads").toAbsolutePath().normalize(), config.getUploadsDirectory());
    }

    @Test
    void rejectsMissingRequiredVariable() {
        Map<String, String> environment = validEnvironment();
        environment.remove("DB_HOST");

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> AppConfig.fromEnvironment(environment)
        );

        assertTrue(exception.getMessage().contains("DB_HOST"));
    }

    @Test
    void rejectsInvalidPort() {
        Map<String, String> environment = validEnvironment();
        environment.put("DB_PORT", "70000");

        assertThrows(IllegalStateException.class, () -> AppConfig.fromEnvironment(environment));
    }

    @Test
    void rejectsUnsafeDatabaseName() {
        Map<String, String> environment = validEnvironment();
        environment.put("DB_NAME", "flashback;DROP");

        assertThrows(IllegalStateException.class, () -> AppConfig.fromEnvironment(environment));
    }

    private static Map<String, String> validEnvironment() {
        return new HashMap<>(Map.of(
                "DB_HOST", "db.example.test",
                "DB_PORT", "3307",
                "DB_NAME", "flashback_test",
                "DB_USER", "flashback_user",
                "DB_PASSWORD", "test-secret",
                "UPLOADS_DIR", "C:\\flashback-uploads"
        ));
    }
}
