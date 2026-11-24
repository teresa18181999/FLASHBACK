package com.flashback.storage;

import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.UUID;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

public final class PrivatePhotoStorage implements PhotoStorage {
    private static final int MAX_IMAGE_BYTES = 10 * 1024 * 1024;
    private static final long MAX_IMAGE_PIXELS = 24_000_000;
    private final Path uploadsDirectory;

    public PrivatePhotoStorage(Path uploadsDirectory) {
        this.uploadsDirectory = Objects.requireNonNull(uploadsDirectory, "uploadsDirectory")
                .toAbsolutePath().normalize();
    }

    @Override
    public StoredPhoto store(byte[] image) throws IOException {
        ImageFormat format = detectFormat(image);
        Path targetDirectory = uploadsDirectory.resolve("photos");
        Files.createDirectories(targetDirectory);
        String fileName = UUID.randomUUID() + format.extension;
        Path target = targetDirectory.resolve(fileName);
        try {
            Files.write(target, image, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return new StoredPhoto("photos/" + fileName, format.contentType);
        } catch (IOException failure) {
            Files.deleteIfExists(target);
            throw failure;
        }
    }

    @Override
    public PhotoContent read(String relativePath) throws IOException {
        Path target = resolve(relativePath);
        byte[] content = Files.readAllBytes(target);
        if (content.length > MAX_IMAGE_BYTES) {
            throw new IOException("La imagen supera el tamaño permitido.");
        }
        if (relativePath.startsWith("seed-photos/") && relativePath.endsWith(".svg")
                && isSvgDocument(content)) {
            return new PhotoContent("image/svg+xml", content);
        }
        ImageFormat format = detectFormat(content);
        return new PhotoContent(format.contentType, content);
    }

    @Override
    public void delete(String relativePath) throws IOException {
        Files.deleteIfExists(resolve(relativePath));
    }

    private Path resolve(String relativePath) throws IOException {
        if (relativePath == null || relativePath.isBlank()) {
            throw new IOException("La referencia de imagen no es válida.");
        }
        Path target = uploadsDirectory.resolve(relativePath).normalize();
        if (!target.startsWith(uploadsDirectory)) {
            throw new IOException("La referencia de imagen no es válida.");
        }
        return target;
    }

    private static ImageFormat detectFormat(byte[] image) throws IOException {
        if (image == null || image.length == 0 || image.length > MAX_IMAGE_BYTES) {
            throw new IOException("La imagen está vacía o supera el tamaño permitido.");
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(image))) {
            if (input == null) {
                throw new IOException("No se pudo interpretar el contenido de imagen.");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("El contenido no corresponde a una imagen admitida.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String formatName = reader.getFormatName().toLowerCase(Locale.ROOT);
                ImageFormat format = switch (formatName) {
                    case "jpg", "jpeg" -> new ImageFormat(".jpg", "image/jpeg");
                    case "png" -> new ImageFormat(".png", "image/png");
                    default -> throw new IOException("El formato de imagen no está admitido.");
                };
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > MAX_IMAGE_PIXELS) {
                    throw new IOException("Las dimensiones de la imagen superan el límite permitido.");
                }
                if (reader.read(0) == null) {
                    throw new IOException("No se pudo decodificar la imagen.");
                }
                return format;
            } catch (IllegalArgumentException invalidImage) {
                throw new IOException("El contenido no corresponde a una imagen válida.", invalidImage);
            } finally {
                reader.dispose();
            }
        }
    }

    private static boolean isSvgDocument(byte[] content) {
        String document = new String(content, StandardCharsets.UTF_8).stripLeading();
        if (document.startsWith("<?xml")) {
            int declarationEnd = document.indexOf("?>");
            if (declarationEnd < 0) {
                return false;
            }
            document = document.substring(declarationEnd + 2).stripLeading();
        }
        return document.startsWith("<svg")
                && (document.length() == 4 || Character.isWhitespace(document.charAt(4))
                || document.charAt(4) == '>');
    }


    private record ImageFormat(String extension, String contentType) {
    }
}
