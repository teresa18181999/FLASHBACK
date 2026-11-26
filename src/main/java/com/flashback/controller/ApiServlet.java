package com.flashback.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.flashback.config.ApplicationServices;
import com.flashback.dto.CreateEventRequest;
import com.flashback.dto.EventDto;
import com.flashback.dto.PhotoContentDto;
import com.flashback.dto.UpdateEventRequest;
import com.flashback.dto.UserDto;
import com.flashback.filter.AuthenticationFilter;
import com.flashback.model.ReportStatus;
import com.flashback.service.ServiceException;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.Part;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@WebServlet("/api/*")
@MultipartConfig(maxFileSize = 10 * 1024 * 1024, maxRequestSize = 11 * 1024 * 1024)
public final class ApiServlet extends HttpServlet {
    private static final int MAX_IMAGE_BYTES = 10 * 1024 * 1024;
    private ApplicationServices services;
    private Clock clock = Clock.systemUTC();

    public ApiServlet() {
    }

    ApiServlet(ApplicationServices services) {
        this.services = Objects.requireNonNull(services, "services");
    }

    @Override
    public void init() throws ServletException {
        if (services == null) {
            Object value = getServletContext().getAttribute(ApplicationServices.class.getName());
            if (!(value instanceof ApplicationServices applicationServices)) {
                throw new ServletException("No se inicializaron los servicios de Flashback.");
            }
            services = applicationServices;
        }
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            dispatch(request, response);
        } catch (ServiceException error) {
            ApiJson.writeError(response, error.httpStatus(), error.code(), error.getMessage());
        } catch (JsonProcessingException | DateTimeParseException | NumberFormatException error) {
            ApiJson.writeError(response, 400, "INVALID_INPUT", "La entrada no tiene un formato válido.");
        } catch (IllegalArgumentException error) {
            ApiJson.writeError(response, 400, "INVALID_INPUT", "La entrada no tiene un formato válido.");
        } catch (Exception error) {
            getServletContext().log("Fallo inesperado al procesar una solicitud de la API.", error);
            ApiJson.writeError(response, 500, "INTERNAL_ERROR", "Se produjo un error inesperado.");
        }
    }

    private void dispatch(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String method = request.getMethod().toUpperCase(Locale.ROOT);
        String path = normalizePath(request.getPathInfo());
        UserDto user = currentUser(request);
        long userId = user == null ? 0 : user.id();

        if ("POST".equals(method) && "/auth/register".equals(path)) {
            JsonNode body = readBody(request);
            var registered = services.authService().register(text(body, "name"), text(body, "email"),
                    text(body, "password"));
            ApiJson.write(response, 201, registered);
            return;
        }
        if ("POST".equals(method) && "/auth/login".equals(path)) {
            JsonNode body = readBody(request);
            UserDto authenticated = services.authService().login(text(body, "email"), text(body, "password"));
            HttpSession session = request.getSession(false);
            if (session == null) {
                session = request.getSession(true);
            } else {
                request.changeSessionId();
            }
            session.setAttribute(AuthenticationFilter.USER_ID_ATTRIBUTE, authenticated.id());
            ApiJson.write(response, 200, authenticated);
            return;
        }
        if ("POST".equals(method) && "/auth/logout".equals(path)) {
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }
        if ("GET".equals(method) && "/auth/session".equals(path)) {
            ApiJson.write(response, 200, user == null ? Map.of("authenticated", false)
                    : Map.of("authenticated", true, "user", user));
            return;
        }

        if (handleAccount(method, path, request, response, user, userId)) {
            return;
        }
        if (handleEvents(method, path, request, response, userId)) {
            return;
        }
        if (handlePhotos(method, path, request, response, user)) {
            return;
        }
        if (handleAdministration(method, path, request, response, userId)) {
            return;
        }
        ApiJson.writeError(response, 404, "ENDPOINT_NOT_FOUND", "El recurso solicitado no existe.");
    }

    private boolean handleAccount(String method, String path, HttpServletRequest request,
                                  HttpServletResponse response, UserDto user, long userId) throws IOException {
        if ("POST".equals(method) && "/me/avatar".equals(path)) {
            ApiJson.write(response, 200, services.photoService().uploadAvatar(userId, readImage(request, 2 * 1024 * 1024)));
            return true;
        }
        String[] parts = segments(path);
        if ("GET".equals(method) && parts.length == 3 && "users".equals(parts[0]) && "avatar".equals(parts[2])) {
            PhotoContentDto content = services.photoService().getAvatar(userId, pathId(parts[1]));
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType(content.contentType());
            response.setHeader("Cache-Control", "private, no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.getOutputStream().write(content.bytes());
            return true;
        }
        if ("GET".equals(method) && "/me".equals(path)) {
            ApiJson.write(response, 200, services.authService().getCurrentUser(userId));
            return true;
        }
        if ("PATCH".equals(method) && "/me".equals(path)) {
            JsonNode body = readBody(request);
            UserDto current = services.authService().getCurrentUser(userId);
            String name = has(body, "name") ? text(body, "name") : current.name();
            String bio = !has(body, "bio") ? current.bio()
                    : body.get("bio").isNull() ? null : text(body, "bio");
            ApiJson.write(response, 200, services.authService().updateProfile(userId, name, bio));
            return true;
        }
        if ("DELETE".equals(method) && "/me".equals(path)) {
            services.accountService().delete(userId);
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return true;
        }
        if ("PUT".equals(method) && "/me/password".equals(path)) {
            JsonNode body = readBody(request);
            ApiJson.write(response, 200, services.authService().changePassword(userId,
                    text(body, "currentPassword"), text(body, "newPassword")));
            return true;
        }
        if ("GET".equals(method) && "/me/stats".equals(path)) {
            ApiJson.write(response, 200, services.accountService().statistics(userId));
            return true;
        }
        if ("GET".equals(method) && "/me/winning-photos".equals(path)) {
            ApiJson.write(response, 200, services.accountService().winningPhotos(userId));
            return true;
        }
        if ("GET".equals(method) && "/me/preferences".equals(path)) {
            UserDto current = services.authService().getCurrentUser(userId);
            ApiJson.write(response, 200, Map.of("showNameOnPhotos", current.showNameOnPhotos()));
            return true;
        }
        if ("PATCH".equals(method) && "/me/preferences".equals(path)) {
            JsonNode body = readBody(request);
            if (!has(body, "showNameOnPhotos") || !body.get("showNameOnPhotos").isBoolean()) {
                throw invalidInput("showNameOnPhotos debe ser booleano.");
            }
            UserDto current = services.authService().getCurrentUser(userId);
            UserDto updated = services.authService().updatePreferences(userId,
                    body.get("showNameOnPhotos").booleanValue(), current.appNotifications());
            ApiJson.write(response, 200, Map.of("showNameOnPhotos", updated.showNameOnPhotos()));
            return true;
        }
        return false;
    }

    private boolean handleEvents(String method, String path, HttpServletRequest request,
                                 HttpServletResponse response, long userId) throws IOException {
        if ("GET".equals(method) && "/event-types".equals(path)) {
            ApiJson.write(response, 200, services.eventTypeService().list());
            return true;
        }
        if ("GET".equals(method) && "/events".equals(path)) {
            List<EventDto> events = services.eventService().listMine(userId);
            String state = request.getParameter("state");
            if (state != null && !List.of("all", "active", "revealed").contains(state)) {
                throw invalidInput("El filtro state debe ser all, active o revealed.");
            }
            if ("active".equals(state)) {
                events = events.stream().filter(EventDto::inProgress).toList();
            } else if ("revealed".equals(state)) {
                events = events.stream().filter(EventDto::revealed).toList();
            }
            ApiJson.write(response, 200, events);
            return true;
        }
        if ("POST".equals(method) && "/events".equals(path)) {
            JsonNode body = readBody(request);
            CreateEventRequest create = new CreateEventRequest(longValue(body, "typeId"), text(body, "name"),
                    dateTime(body, "startsAt"), dateTime(body, "revealsAt"), intValue(body, "maxPhotos"));
            ApiJson.write(response, 201, services.eventService().create(userId, create));
            return true;
        }
        if ("POST".equals(method) && "/events/join".equals(path)) {
            JsonNode body = readBody(request);
            if (has(body, "expectedUserId") && longValue(body, "expectedUserId") != userId) {
                throw new ServiceException(409, "SESSION_CHANGED",
                        "La sesión cambió; actualiza la página antes de unirte al evento.");
            }
            ApiJson.write(response, 200, services.eventService().join(userId, text(body, "code")));
            return true;
        }

        String[] parts = segments(path);
        if (parts.length >= 2 && "events".equals(parts[0])) {
            long eventId = pathId(parts[1]);
            if (parts.length == 2) {
                if ("GET".equals(method)) {
                    ApiJson.write(response, 200, services.eventService().get(userId, eventId));
                    return true;
                }
                if ("PATCH".equals(method)) {
                    JsonNode body = readBody(request);
                    UpdateEventRequest update = new UpdateEventRequest(nullableLong(body, "typeId"),
                            nullableText(body, "name"), nullableDateTime(body, "startsAt"),
                            nullableDateTime(body, "revealsAt"), nullableInteger(body, "maxPhotos"));
                    ApiJson.write(response, 200, services.eventService().update(userId, eventId, update));
                    return true;
                }
                if ("DELETE".equals(method)) {
                    services.eventService().delete(userId, eventId);
                    response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                    return true;
                }
            }
            if (parts.length == 3 && "invitation".equals(parts[2]) && "GET".equals(method)) {
                ApiJson.write(response, 200, Map.of("code", services.eventService().invitationCode(userId, eventId)));
                return true;
            }
            if (parts.length == 3 && "participants".equals(parts[2]) && "GET".equals(method)) {
                ApiJson.write(response, 200, services.eventService().participants(userId, eventId));
                return true;
            }
            if (parts.length == 4 && "participants".equals(parts[2]) && "DELETE".equals(method)) {
                services.eventService().expel(userId, eventId, pathId(parts[3]));
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return true;
            }
            if (parts.length == 3 && "challenges".equals(parts[2])) {
                if ("GET".equals(method)) {
                    ApiJson.write(response, 200, services.challengeService().list(userId, eventId));
                    return true;
                }
                if ("POST".equals(method)) {
                    ApiJson.write(response, 201, services.challengeService().create(userId, eventId,
                            text(readBody(request), "description")));
                    return true;
                }
            }
            if (parts.length == 4 && "challenges".equals(parts[2])) {
                long challengeId = pathId(parts[3]);
                if ("PATCH".equals(method)) {
                    ApiJson.write(response, 200, services.challengeService().update(userId, eventId, challengeId,
                            text(readBody(request), "description")));
                    return true;
                }
                if ("DELETE".equals(method)) {
                    services.challengeService().delete(userId, eventId, challengeId);
                    response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                    return true;
                }
            }
            if (parts.length == 3 && "shots".equals(parts[2]) && "GET".equals(method)) {
                ApiJson.write(response, 200, services.photoService().getShots(userId, eventId));
                return true;
            }
            if (parts.length == 3 && "photos".equals(parts[2])) {
                if ("GET".equals(method)) {
                    ApiJson.write(response, 200, services.photoService().listRevealed(userId, eventId));
                    return true;
                }
                if ("POST".equals(method)) {
                    byte[] image = readImage(request);
                    Long challengeId = queryId(request, "challengeId");
                    ApiJson.write(response, 201, services.photoService().capture(userId, eventId, challengeId,
                            image));
                    return true;
                }
            }
            if (parts.length == 3 && "votes".equals(parts[2]) && "POST".equals(method)) {
                ApiJson.write(response, 201, services.voteService().cast(userId, eventId,
                        longValue(readBody(request), "photoId")));
                return true;
            }
            if (parts.length == 3 && "results".equals(parts[2]) && "GET".equals(method)) {
                ApiJson.write(response, 200, services.voteService().results(userId, eventId));
                return true;
            }
        }
        return false;
    }

    private boolean handlePhotos(String method, String path, HttpServletRequest request,
                                 HttpServletResponse response, UserDto user) throws IOException {
        String[] parts = segments(path);
        if (parts.length < 2 || !"photos".equals(parts[0])) {
            return false;
        }
        long photoId = pathId(parts[1]);
        if (parts.length == 2 && "GET".equals(method)) {
            ApiJson.write(response, 200, services.photoService().getMetadata(user.id(), photoId));
            return true;
        }
        if (parts.length == 2 && "DELETE".equals(method)) {
            services.photoService().delete(user.id(), photoId);
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return true;
        }
        if (parts.length == 3 && "content".equals(parts[2]) && "GET".equals(method)) {
            PhotoContentDto content = "ADMIN".equals(user.role())
                    ? services.adminService().reportedPhotoContent(user.id(), photoId)
                    : services.photoService().getContent(user.id(), photoId);
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType(content.contentType());
            response.setHeader("Cache-Control", "private, no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.getOutputStream().write(content.bytes());
            return true;
        }
        if (parts.length == 3 && "reports".equals(parts[2]) && "POST".equals(method)) {
            services.photoService().report(user.id(), photoId, text(readBody(request), "reason"));
            response.setStatus(HttpServletResponse.SC_CREATED);
            return true;
        }
        return false;
    }

    private boolean handleAdministration(String method, String path, HttpServletRequest request,
                                         HttpServletResponse response, long adminId) throws IOException {
        if ("GET".equals(method) && "/admin/stats".equals(path)) {
            ApiJson.write(response, 200, services.adminService().statistics(adminId));
            return true;
        }
        if ("GET".equals(method) && "/admin/events".equals(path)) {
            ApiJson.write(response, 200, services.adminService().events(adminId));
            return true;
        }
        if ("GET".equals(method) && "/admin/users".equals(path)) {
            String search = request.getParameter("search");
            int page = queryInteger(request, "page", 0);
            int size = queryInteger(request, "size", 50);
            if (page < 0 || size < 1 || size > 100) {
                throw invalidInput("La paginación no es válida.");
            }
            List<UserDto> users = services.adminService().users(adminId).stream()
                    .filter(candidate -> search == null || candidate.name().toLowerCase(Locale.ROOT)
                            .contains(search.toLowerCase(Locale.ROOT))
                            || candidate.email().toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT)))
                    .toList();
            long offset = (long) page * size;
            int from = (int) Math.min(offset, users.size());
            int to = Math.min(from + size, users.size());
            ApiJson.write(response, 200, Map.of("items", users.subList(from, to), "page", page, "size", size,
                    "total", users.size()));
            return true;
        }
        if ("GET".equals(method) && "/admin/reports".equals(path)) {
            String state = request.getParameter("state");
            ReportStatus status = state == null || state.isBlank() ? null : enumValue(ReportStatus.class, state);
            ApiJson.write(response, 200, services.adminService().reports(adminId, status));
            return true;
        }
        String[] parts = segments(path);
        if (parts.length >= 3 && "admin".equals(parts[0]) && "users".equals(parts[1])) {
            long targetId = pathId(parts[2]);
            if (parts.length == 3 && "GET".equals(method)) {
                ApiJson.write(response, 200, services.adminService().user(adminId, targetId));
                return true;
            }
            if (parts.length == 3 && "DELETE".equals(method)) {
                services.adminService().deleteUser(adminId, targetId);
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return true;
            }
            if (parts.length == 4 && "status".equals(parts[3]) && "PATCH".equals(method)) {
                JsonNode body = readBody(request);
                if (!has(body, "blocked") || !body.get("blocked").isBoolean()) {
                    throw invalidInput("blocked debe ser booleano.");
                }
                ApiJson.write(response, 200, services.adminService().setBlocked(adminId, targetId,
                        body.get("blocked").booleanValue()));
                return true;
            }
        }
        if (parts.length == 3 && "admin".equals(parts[0]) && "reports".equals(parts[1])) {
            long reportId = pathId(parts[2]);
            if ("PATCH".equals(method)) {
                ReportStatus status = enumValue(ReportStatus.class, text(readBody(request), "status"));
                ApiJson.write(response, 200, services.adminService().updateReport(adminId, reportId, status));
                return true;
            }
        }
        if (parts.length == 3 && "admin".equals(parts[0]) && "photos".equals(parts[1])
                && "DELETE".equals(method)) {
            services.adminService().removeReportedPhoto(adminId, pathId(parts[2]));
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return true;
        }
        return false;
    }

    private byte[] readImage(HttpServletRequest request) throws IOException {
        return readImage(request, MAX_IMAGE_BYTES);
    }

    private byte[] readImage(HttpServletRequest request, int maxBytes) throws IOException {
        try {
            Part part = request.getPart("image");
            if (part == null || part.getSize() < 1 || part.getSize() > maxBytes) {
                throw invalidInput("Debes enviar una imagen dentro del límite permitido en el campo image.");
            }
            try (InputStream input = part.getInputStream()) {
                byte[] image = input.readNBytes(maxBytes + 1);
                if (image.length != part.getSize() || !hasSupportedImageSignature(image)) {
                    throw invalidInput("El contenido no es una imagen JPEG o PNG válida.");
                }
                validateImageContent(image);
                return image;
            }
        } catch (IOException | ServletException | IllegalStateException failure) {
            throw invalidInput("No se pudo leer la imagen multipart o supera el tamaño permitido.");
        }
    }

    private static boolean hasSupportedImageSignature(byte[] image) {
        byte[] jpeg = {(byte) 0xff, (byte) 0xd8, (byte) 0xff};
        byte[] png = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
        return startsWith(image, jpeg) || startsWith(image, png);
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int index = 0; index < prefix.length; index++) {
            if (bytes[index] != prefix[index]) {
                return false;
            }
        }
        return true;
    }

    private static void validateImageContent(byte[] image) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(image))) {
            if (input == null) {
                throw invalidInput("El contenido de la imagen no es válido.");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw invalidInput("El contenido de la imagen no es válido.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!"jpeg".equals(format) && !"jpg".equals(format) && !"png".equals(format)) {
                    throw invalidInput("Solo se admiten imágenes JPEG o PNG.");
                }
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > 24_000_000
                        || reader.read(0) == null) {
                    throw invalidInput("Las dimensiones o el contenido de la imagen no son válidos.");
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException error) {
            if (error instanceof ServiceException serviceException) {
                throw serviceException;
            }
            throw invalidInput("El contenido de la imagen no es válido.");
        }
    }

    private static JsonNode readBody(HttpServletRequest request) throws IOException {
        JsonNode body;
        try {
            body = ApiJson.mapper().readTree(request.getInputStream());
        } catch (JsonProcessingException error) {
            throw error;
        }
        if (body == null || !body.isObject()) {
            throw invalidInput("El cuerpo JSON debe ser un objeto.");
        }
        return body;
    }

    private static String text(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || !value.isTextual()) {
            throw invalidInput("El campo " + field + " es obligatorio y debe ser texto.");
        }
        return value.textValue();
    }

    private static String nullableText(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw invalidInput("El campo " + field + " debe ser texto.");
        }
        return value.textValue();
    }

    private static long longValue(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) {
            throw invalidInput("El campo " + field + " debe ser un identificador positivo.");
        }
        return value.longValue();
    }

    private static Long nullableLong(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) {
            throw invalidInput("El campo " + field + " debe ser un identificador positivo.");
        }
        return value.longValue();
    }

    private static int intValue(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt()) {
            throw invalidInput("El campo " + field + " debe ser un entero.");
        }
        return value.intValue();
    }

    private static Integer nullableInteger(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw invalidInput("El campo " + field + " debe ser un entero.");
        }
        return value.intValue();
    }

    private static LocalDateTime dateTime(JsonNode body, String field) {
        return parseDateTime(text(body, field), field);
    }

    private static LocalDateTime nullableDateTime(JsonNode body, String field) {
        String value = nullableText(body, field);
        return value == null ? null : parseDateTime(value, field);
    }

    private static LocalDateTime parseDateTime(String value, String field) {
        try {
            try {
                return OffsetDateTime.parse(value).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
            } catch (DateTimeParseException noOffset) {
                return LocalDateTime.parse(value);
            }
        } catch (DateTimeParseException error) {
            throw invalidInput("El campo " + field + " debe ser una fecha ISO 8601.");
        }
    }

    private static boolean has(JsonNode body, String field) {
        return body.has(field);
    }

    private static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static String[] segments(String path) {
        return Arrays.stream(path.split("/"))
                .filter(segment -> !segment.isBlank())
                .toArray(String[]::new);
    }

    private static long pathId(String value) {
        try {
            long id = Long.parseLong(value);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // Mapped to the uniform invalid-input response below.
        }
        throw invalidInput("El identificador de ruta debe ser positivo.");
    }

    private static Long queryId(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        return value == null || value.isBlank() ? null : pathId(value);
    }

    private static int queryInteger(HttpServletRequest request, String name, int defaultValue) {
        String value = request.getParameter(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException error) {
            throw invalidInput("El parámetro " + name + " debe ser un entero.");
        }
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException error) {
            throw invalidInput("El valor del estado no es válido.");
        }
    }

    private static UserDto currentUser(HttpServletRequest request) {
        Object user = request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE);
        return user instanceof UserDto current ? current : null;
    }

    private static ServiceException invalidInput(String message) {
        return new ServiceException(400, "INVALID_INPUT", message);
    }
}
