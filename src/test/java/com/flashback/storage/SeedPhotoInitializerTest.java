package com.flashback.storage;

import com.flashback.config.ApplicationStartupListener;
import jakarta.servlet.annotation.WebListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeedPhotoInitializerTest {
    private static final Pattern SEEDED_PHOTO_PATH = Pattern.compile("'((?:seed-photos/)[^']+\\.svg)'");

    @TempDir
    Path temporaryDirectory;

    @Test
    void copiesEverySqlSeedImageAndPreservesExistingFiles() throws IOException {
        Path uploadsDirectory = temporaryDirectory.resolve("uploads");
        String initSql = Files.readString(Path.of("db", "init.sql"), StandardCharsets.UTF_8);
        Matcher paths = SEEDED_PHOTO_PATH.matcher(initSql);
        Set<String> sqlPhotoPaths = new HashSet<>();
        while (paths.find()) {
            sqlPhotoPaths.add(paths.group(1));
        }

        Path existingPhoto = uploadsDirectory.resolve("seed-photos/lisboa-01.svg");
        Files.createDirectories(existingPhoto.getParent());
        Files.writeString(existingPhoto, "preserve-existing-upload", StandardCharsets.UTF_8);

        SeedPhotoInitializer.copyMissingPhotos(uploadsDirectory);
        SeedPhotoInitializer.copyMissingPhotos(uploadsDirectory);

        assertEquals(13, sqlPhotoPaths.size(), "Cada foto sembrada debe apuntar a un recurso distinto.");
        assertEquals("preserve-existing-upload", Files.readString(existingPhoto, StandardCharsets.UTF_8));
        assertTrue(sqlPhotoPaths.stream()
                .map(uploadsDirectory::resolve)
                .allMatch(Files::isRegularFile), "Cada ruta SQL debe existir en UPLOADS_DIR tras el arranque.");
        try (Stream<Path> copiedFiles = Files.list(uploadsDirectory.resolve("seed-photos"))) {
            assertEquals(13L, copiedFiles.count());
        }
    }

    @Test
    void startupListenerIsRegisteredForServletApplicationStartup() {
        assertTrue(ApplicationStartupListener.class.isAnnotationPresent(WebListener.class));
    }
}