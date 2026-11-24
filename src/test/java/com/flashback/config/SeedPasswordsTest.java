package com.flashback.config;

import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeedPasswordsTest {
    private static final String TEST_PASSWORD = "Flashback2026";
    private static final Pattern BCRYPT_HASH = Pattern.compile("\\$2a\\$10\\$[./A-Za-z0-9]{53}");

    @Test
    void allDevelopmentUsersUseTheDocumentedBcryptPassword() throws IOException {
        assertTrue(TEST_PASSWORD.length() >= 8);
        assertTrue(TEST_PASSWORD.chars().anyMatch(Character::isUpperCase));
        assertTrue(TEST_PASSWORD.chars().anyMatch(Character::isDigit));

        String initSql = Files.readString(Path.of("db", "init.sql"), StandardCharsets.UTF_8);
        int usersStart = initSql.indexOf("INSERT INTO usuarios");
        int eventsStart = initSql.indexOf("INSERT INTO eventos", usersStart);
        String userSeeds = initSql.substring(usersStart, eventsStart);
        Matcher hashes = BCRYPT_HASH.matcher(userSeeds);
        int verifiedUsers = 0;

        while (hashes.find()) {
            assertTrue(BCrypt.checkpw(TEST_PASSWORD, hashes.group()),
                    "Cada usuario de prueba debe aceptar la contraseña documentada.");
            verifiedUsers++;
        }

        assertEquals(5, verifiedUsers, "Deben existir cinco cuentas de prueba con hash BCrypt.");
    }
}