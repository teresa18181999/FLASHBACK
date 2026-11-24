package com.flashback.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public final class SeedPhotoInitializer {
    private static final String RESOURCE_DIRECTORY = "/seed-photos/";
    private static final Path TARGET_DIRECTORY = Path.of("seed-photos");
    private static final List<String> PHOTO_NAMES = List.of(
            "lisboa-01.svg",
            "lisboa-02.svg",
            "lisboa-03.svg",
            "lisboa-04.svg",
            "lisboa-05.svg",
            "cumple-01.svg",
            "cumple-02.svg",
            "cumple-03.svg",
            "cumple-04.svg",
            "cumple-05.svg",
            "cumple-06.svg",
            "cumple-07.svg",
            "cumple-08.svg"
    );

    private SeedPhotoInitializer() {
    }

    public static void copyMissingPhotos(Path uploadsDirectory) throws IOException {
        Path normalizedUploadsDirectory = Objects.requireNonNull(uploadsDirectory, "uploadsDirectory")
                .toAbsolutePath()
                .normalize();
        Path targetDirectory = normalizedUploadsDirectory.resolve(TARGET_DIRECTORY);
        Files.createDirectories(targetDirectory);

        for (String photoName : PHOTO_NAMES) {
            copyIfMissing(photoName, targetDirectory.resolve(photoName));
        }
    }

    private static void copyIfMissing(String photoName, Path target) throws IOException {
        String resourceName = RESOURCE_DIRECTORY + photoName;
        try (InputStream input = SeedPhotoInitializer.class.getResourceAsStream(resourceName)) {
            if (input == null) {
                throw new IOException("No se encontró el recurso de imagen de prueba " + photoName + ".");
            }
            try {
                Files.copy(input, target);
            } catch (FileAlreadyExistsException ignored) {
                // Preserve uploads already present in the private storage directory.
            }
        }
    }
}