package com.flashback.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrivatePhotoStorageTest {
    @TempDir
    Path uploadsDirectory;

    @Test
    void storesAndReadsAValidatedPng() throws IOException {
        PrivatePhotoStorage storage = new PrivatePhotoStorage(uploadsDirectory);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output);

        StoredPhoto saved = storage.store(output.toByteArray());
        PhotoContent content = storage.read(saved.relativePath());

        assertTrue(saved.relativePath().startsWith("photos/"));
        assertEquals("image/png", saved.contentType());
        assertEquals("image/png", content.contentType());
    }

    @Test
    void rejectsContentWithOnlyAnImageSignature() {
        PrivatePhotoStorage storage = new PrivatePhotoStorage(uploadsDirectory);
        byte[] fakePng = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};

        assertThrows(IOException.class, () -> storage.store(fakePng));
        assertTrue(Files.notExists(uploadsDirectory.resolve("photos")));
    }

    @Test
    void readsOnlySeedSvgDocumentsAsSvg() throws IOException {
        Path seedDirectory = Files.createDirectories(uploadsDirectory.resolve("seed-photos"));
        Files.writeString(seedDirectory.resolve("example.svg"), "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>");
        PrivatePhotoStorage storage = new PrivatePhotoStorage(uploadsDirectory);

        assertEquals("image/svg+xml", storage.read("seed-photos/example.svg").contentType());
        assertThrows(IOException.class, () -> storage.store("<svg></svg>".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsPathsOutsideUploadsDirectory() {
        PrivatePhotoStorage storage = new PrivatePhotoStorage(uploadsDirectory);

        assertThrows(IOException.class, () -> storage.read("../outside.png"));
        assertThrows(IOException.class, () -> storage.delete("../outside.png"));
    }
}