package com.flashback.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.flashback.config.ApplicationServices;
import com.flashback.dao.ChallengeDao;
import com.flashback.dao.EventDao;
import com.flashback.dao.EventTypeDao;
import com.flashback.dao.ParticipantDao;
import com.flashback.dao.PhotoDao;
import com.flashback.dao.ReportDao;
import com.flashback.dao.UserDao;
import com.flashback.dao.VoteDao;
import com.flashback.dto.UserDto;
import com.flashback.filter.AdminRoleFilter;
import com.flashback.filter.AuthenticationFilter;
import com.flashback.model.Event;
import com.flashback.model.EventType;
import com.flashback.model.Participant;
import com.flashback.model.ParticipantId;
import com.flashback.model.ParticipantStatus;
import com.flashback.model.Photo;
import com.flashback.model.Report;
import com.flashback.model.ReportStatus;
import com.flashback.model.User;
import com.flashback.model.UserRole;
import com.flashback.model.Vote;
import com.flashback.service.AccountService;
import com.flashback.service.AdminService;
import com.flashback.service.AuthService;
import com.flashback.service.ChallengeService;
import com.flashback.service.DaoContext;
import com.flashback.service.EventService;
import com.flashback.service.EventTypeService;
import com.flashback.service.PhotoService;
import com.flashback.service.TransactionManager;
import com.flashback.service.VoteService;
import com.flashback.storage.PhotoStorage;
import com.flashback.storage.PhotoContent;
import com.flashback.storage.StoredPhoto;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ReadListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.Part;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApiControllerTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 1, 12, 0);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void reportServiceBoundaryDoesNotExposeModelTypes() throws Exception {
        assertEquals(String.class, AdminService.class.getMethod("reports", long.class, String.class)
                .getParameterTypes()[1]);
        assertEquals(String.class, AdminService.class.getMethod("updateReport", long.class, long.class, String.class)
                .getParameterTypes()[2]);
    }

    @Test
    void reportStatusInputKeepsHttpValidationAndDtoOutput() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(1L)).thenReturn(Optional.of(fixture.user(1, UserRole.ADMIN, false)));
        Report report = new Report(10, 501, 3, "motivo", ReportStatus.PENDIENTE, NOW);
        when(fixture.reports.findById(10L)).thenReturn(Optional.of(report));
        when(fixture.reports.update(any(Report.class))).thenAnswer(invocation -> invocation.getArgument(0));

        HttpServletRequest request = fixture.request("PATCH", "/admin/reports/10", "{\"status\":\"RESUELTO\"}");
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
        HttpServletResponse response = fixture.response();
        fixture.servlet.service(request, response);
        verify(response).setStatus(200);
        assertEquals("RESUELTO", ApiJson.mapper().readTree(fixture.responseBody()).get("status").asText());

        for (String value : List.of("DESCONOCIDO", "PENDIENTE")) {
            request = fixture.request("PATCH", "/admin/reports/10", "{\"status\":\"" + value + "\"}");
            when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
            response = fixture.response();
            fixture.servlet.service(request, response);
            verify(response).setStatus(400);
            assertError(fixture.responseBody(), value.equals("PENDIENTE") ? "INVALID_REPORT_STATUS" : "INVALID_INPUT");
        }

        request = fixture.request("GET", "/admin/reports", null);
        when(request.getParameter("state")).thenReturn("DESCONOCIDO");
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
        response = fixture.response();
        fixture.servlet.service(request, response);
        verify(response).setStatus(400);
        assertError(fixture.responseBody(), "INVALID_INPUT");
    }

    @Test
    void adminEventsAndStatsIncludeActiveCountsAndNames() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(1L)).thenReturn(Optional.of(fixture.user(1, UserRole.ADMIN, false)));
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.user(2, UserRole.USUARIO, false)));
        Event active = new Event(100, 1, 2, "Evento", NOW, NOW.plusHours(1), 10, "SECRET");
        Event revealed = new Event(101, 1, 2, "Terminado", NOW.minusHours(1), NOW, 10, "SECRET2");
        Event future = new Event(102, 1, 2, "Futuro", NOW.plusHours(1), NOW.plusHours(2), 10, "SECRET3");
        when(fixture.events.findAll()).thenReturn(List.of(active, revealed, future));
        when(fixture.eventTypes.findById(1L)).thenReturn(Optional.of(new EventType(1, "Fiesta")));
        when(fixture.participants.findByEventId(100L)).thenReturn(List.of(
                new Participant(100, 2, ParticipantStatus.ACTIVO, 0, NOW),
                new Participant(100, 3, ParticipantStatus.EXPULSADO, 0, NOW)));
        HttpServletRequest request = fixture.request("GET", "/admin/events", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
        HttpServletResponse response = fixture.response();
        fixture.servlet.service(request, response);
        JsonNode events = ApiJson.mapper().readTree(fixture.responseBody());
        assertEquals("Fiesta", events.get(0).get("typeName").asText());
        assertEquals("Test", events.get(0).get("hostName").asText());
        assertEquals(1, events.get(0).get("participantCount").asInt());
        assertEquals(true, events.get(0).get("inProgress").asBoolean());
        assertEquals(true, events.get(1).get("revealed").asBoolean());
        assertFalse(events.get(0).has("invitationCode"));

        request = fixture.request("GET", "/admin/stats", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
        response = fixture.response();
        fixture.servlet.service(request, response);
        JsonNode stats = ApiJson.mapper().readTree(fixture.responseBody());
        assertEquals(3, stats.get("events").asInt());
        assertEquals(1, stats.get("activeEvents").asInt());
    }

    @Test
    void adminReportsExposePhotoAuthorAndRevealStateWithoutPrivateContent() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(1L)).thenReturn(Optional.of(fixture.user(1, UserRole.ADMIN, false)));
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.user(2, UserRole.USUARIO, false)));
        when(fixture.users.findById(3L)).thenReturn(Optional.of(new User(3, "Denunciante", "reporter@example.com",
                "unused", null, UserRole.USUARIO, false, true, true, NOW)));
        when(fixture.reports.findAll()).thenReturn(List.of(
                new Report(10, 501, 3, "motivo", ReportStatus.PENDIENTE, NOW),
                new Report(11, 502, 3, "motivo", ReportStatus.RESUELTO, NOW)));
        when(fixture.photos.findById(501L)).thenReturn(Optional.of(new Photo(501, 100, 2, null, 1, "private/hidden.jpg", NOW, false)));
        when(fixture.photos.findById(502L)).thenReturn(Optional.of(new Photo(502, 101, 2, null, 1, "private/removed.jpg", NOW, true)));
        when(fixture.events.findById(100L)).thenReturn(Optional.of(new Event(100, 1, 2, "Oculto", NOW, NOW.plusHours(1), 10, "SECRET")));
        when(fixture.events.findById(101L)).thenReturn(Optional.of(new Event(101, 1, 2, "Revelado", NOW.minusHours(1), NOW, 10, "SECRET")));
        HttpServletRequest request = fixture.request("GET", "/admin/reports", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
        HttpServletResponse response = fixture.response();
        fixture.servlet.service(request, response);
        JsonNode reports = ApiJson.mapper().readTree(fixture.responseBody());
        assertEquals(3, reports.get(0).get("userId").asInt());
        assertEquals("Denunciante", reports.get(0).get("reporterName").asText());
        assertEquals(2, reports.get(0).get("authorId").asInt());
        assertEquals("Test", reports.get(0).get("authorName").asText());
        assertEquals("Oculto", reports.get(0).get("eventName").asText());
        assertFalse(reports.get(0).get("photoRevealed").asBoolean());
        assertFalse(reports.get(0).get("photoWithdrawn").asBoolean());
        assertEquals(true, reports.get(1).get("photoRevealed").asBoolean());
        assertEquals(true, reports.get(1).get("photoWithdrawn").asBoolean());
        assertEquals(12, reports.get(0).size());
        assertFalse(fixture.responseBody().contains("private/"));
        verify(fixture.storage, never()).read(any());

        when(fixture.reports.findByStatus(ReportStatus.RESUELTO)).thenReturn(List.of(
                new Report(11, 502, 3, "motivo", ReportStatus.RESUELTO, NOW)));
        request = fixture.request("GET", "/admin/reports", null);
        when(request.getParameter("state")).thenReturn("RESUELTO");
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
        response = fixture.response();
        fixture.servlet.service(request, response);
        reports = ApiJson.mapper().readTree(fixture.responseBody());
        assertEquals(1, reports.size());
        assertEquals("Denunciante", reports.get(0).get("reporterName").asText());
        assertEquals("Test", reports.get(0).get("authorName").asText());
    }

    @Test
    void protectedRequestWithoutSessionReturns401WithUniformJsonError() throws Exception {
        Fixture fixture = new Fixture();
        AuthenticationFilter filter = new AuthenticationFilter();
        FilterConfig config = mock(FilterConfig.class);
        ServletContext context = mock(ServletContext.class);
        when(config.getServletContext()).thenReturn(context);
        when(context.getAttribute(ApplicationServices.class.getName())).thenReturn(fixture.services);
        filter.init(config);
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = fixture.response();
        when(request.getPathInfo()).thenReturn("/events");
        when(request.getSession(false)).thenReturn(null);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(response).setStatus(401);
        assertError(fixture.responseBody(), "AUTHENTICATION_REQUIRED");
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void blockedAccountInvalidatesAnExistingSession() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.user(2, UserRole.USUARIO, true)));
        AuthenticationFilter filter = new AuthenticationFilter();
        FilterConfig config = mock(FilterConfig.class);
        ServletContext context = mock(ServletContext.class);
        when(config.getServletContext()).thenReturn(context);
        when(context.getAttribute(ApplicationServices.class.getName())).thenReturn(fixture.services);
        filter.init(config);
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = fixture.response();
        HttpSession session = mock(HttpSession.class);
        when(request.getPathInfo()).thenReturn("/events");
        when(request.getSession(false)).thenReturn(session);
        when(session.getAttribute(AuthenticationFilter.USER_ID_ATTRIBUTE)).thenReturn(2L);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(session).invalidate();
        verify(response).setStatus(403);
        assertError(fixture.responseBody(), "USER_BLOCKED");
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void unexpectedSessionValidationFailureReturnsUniform500JsonError() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(2L)).thenThrow(new IllegalStateException("database unavailable"));
        AuthenticationFilter filter = new AuthenticationFilter();
        FilterConfig config = mock(FilterConfig.class);
        ServletContext context = mock(ServletContext.class);
        when(config.getServletContext()).thenReturn(context);
        when(context.getAttribute(ApplicationServices.class.getName())).thenReturn(fixture.services);
        filter.init(config);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getServletContext()).thenReturn(context);
        HttpServletResponse response = fixture.response();
        HttpSession session = mock(HttpSession.class);
        when(request.getPathInfo()).thenReturn("/events");
        when(request.getSession(false)).thenReturn(session);
        when(session.getAttribute(AuthenticationFilter.USER_ID_ATTRIBUTE)).thenReturn(2L);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(response).setStatus(500);
        assertError(fixture.responseBody(), "INTERNAL_ERROR");
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void nonAdminRequestToAdminFilterReturns403() throws Exception {
        Fixture fixture = new Fixture();
        AdminRoleFilter filter = new AdminRoleFilter();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = fixture.response();
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(2, "USUARIO"));
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(response).setStatus(403);
        assertError(fixture.responseBody(), "ADMIN_REQUIRED");
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void adminCannotBlockTheirOwnAccount() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(1L)).thenReturn(Optional.of(fixture.user(1, UserRole.ADMIN, false)));
        HttpServletRequest request = fixture.request("PATCH", "/admin/users/1/status", "{\"blocked\":true}");
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        verify(response).setStatus(409);
        assertError(fixture.responseBody(), "CANNOT_BLOCK_SELF");
        verify(fixture.users, never()).update(any());
    }

    @Test
    void adminCannotDeleteTheirOwnAccount() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(1L)).thenReturn(Optional.of(fixture.user(1, UserRole.ADMIN, false)));
        HttpServletRequest request = fixture.request("DELETE", "/admin/users/1", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        verify(response).setStatus(409);
        assertError(fixture.responseBody(), "CANNOT_DELETE_SELF");
        verify(fixture.users, never()).deleteById(1L);
        verify(fixture.storage, never()).delete(any());
    }

    @Test
    void invalidRegistrationBodyReturns400WithUniformJsonError() throws Exception {
        Fixture fixture = new Fixture();
        HttpServletRequest request = fixture.request("POST", "/auth/register", "{}");
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        verify(response).setStatus(400);
        assertError(fixture.responseBody(), "INVALID_INPUT");
    }

    @Test
    void activeEventsEndpointUsesUtcStateAndExcludesExpelledParticipants() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(1L)).thenReturn(Optional.of(fixture.user(1, UserRole.USUARIO, false)));
        when(fixture.participants.findAll()).thenReturn(java.util.List.of(
                new Participant(100, 1, ParticipantStatus.ACTIVO, 0, NOW.minusDays(1)),
                new Participant(101, 1, ParticipantStatus.EXPULSADO, 0, NOW.minusDays(1)),
                new Participant(102, 1, ParticipantStatus.ACTIVO, 0, NOW.minusDays(1))));
        when(fixture.events.findById(100L)).thenReturn(Optional.of(new Event(100, 1, 1, "En curso",
                NOW.minusHours(1), NOW.plusHours(1), 10, "ACTIVE1")));
        when(fixture.events.findById(101L)).thenReturn(Optional.of(new Event(101, 1, 1, "Expulsado",
                NOW.minusHours(1), NOW.plusHours(1), 10, "EXPEL01")));
        when(fixture.events.findById(102L)).thenReturn(Optional.of(new Event(102, 1, 1, "Futuro",
                NOW.plusHours(1), NOW.plusHours(2), 10, "FUTURE1")));
        HttpServletRequest request = fixture.request("GET", "/events", null);
        when(request.getParameter("state")).thenReturn("active");
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE))
                .thenReturn(fixture.userDto(1, "USUARIO"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        JsonNode body = ApiJson.mapper().readTree(fixture.responseBody());
        assertEquals(1, body.size());
        assertEquals(100L, body.get(0).get("id").longValue());
        assertEquals(true, body.get(0).get("inProgress").booleanValue());
        assertEquals(false, body.get(0).get("revealed").booleanValue());
    }

    @Test
    void participantListReturnsNamesAndShotCountsWithoutSensitiveUserData() throws Exception {
        Fixture fixture = new Fixture();
        User host = new User(1, "Teresa Pedrero", "teresa@example.com", "private-hash", null,
                UserRole.USUARIO, false, true, true, NOW.minusDays(2));
        User participant = new User(2, "Ian García", "ian@example.com", "another-private-hash", null,
                UserRole.USUARIO, false, true, true, NOW.minusDays(1));
        when(fixture.users.findById(1L)).thenReturn(Optional.of(host));
        when(fixture.users.findById(2L)).thenReturn(Optional.of(participant));
        when(fixture.participants.findById(new ParticipantId(100, 1))).thenReturn(Optional.of(
                new Participant(100, 1, ParticipantStatus.ACTIVO, 1, NOW.minusDays(2))));
        when(fixture.participants.findByEventId(100)).thenReturn(java.util.List.of(
                new Participant(100, 1, ParticipantStatus.ACTIVO, 1, NOW.minusDays(2)),
                new Participant(100, 2, ParticipantStatus.ACTIVO, 3, NOW.minusMinutes(5))));
        HttpServletRequest request = fixture.request("GET", "/events/100/participants", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE))
                .thenReturn(fixture.userDto(1, "USUARIO"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        String json = fixture.responseBody();
        JsonNode body = ApiJson.mapper().readTree(json);
        assertEquals(2, body.size());
        assertEquals("Teresa Pedrero", body.get(0).get("name").textValue());
        assertEquals(1, body.get(0).get("shotsTaken").intValue());
        assertEquals(NOW.minusDays(2).toInstant(ZoneOffset.UTC),
                Instant.parse(body.get(0).get("joinedAt").textValue()));
        assertEquals("Ian García", body.get(1).get("name").textValue());
        assertEquals(3, body.get(1).get("shotsTaken").intValue());
        assertFalse(json.contains("\"email\""));
        assertFalse(json.contains("teresa@example.com"));
        assertFalse(json.contains("ian@example.com"));
        assertFalse(json.contains("private-hash"));
        assertFalse(json.contains("storagePath"));
    }

    @Test
    void loginRenewsAnExistingSessionBeforeStoringUserId() throws Exception {
        Fixture fixture = new Fixture();
        String passwordHash = org.mindrot.jbcrypt.BCrypt.hashpw("Password123", org.mindrot.jbcrypt.BCrypt.gensalt(4));
        User user = new User(2, "Test", "test@example.com", passwordHash, null, UserRole.USUARIO, false,
                true, true, NOW.minusDays(1));
        when(fixture.users.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        HttpServletRequest request = fixture.request("POST", "/auth/login",
                "{\"email\":\"test@example.com\",\"password\":\"Password123\"}");
        HttpServletResponse response = fixture.response();
        HttpSession session = mock(HttpSession.class);
        when(request.getSession(false)).thenReturn(session);
        when(request.getSession(true)).thenReturn(session);

        fixture.servlet.service(request, response);

        verify(request).changeSessionId();
        verify(session).setAttribute(AuthenticationFilter.USER_ID_ATTRIBUTE, 2L);
        verify(response).setStatus(200);
    }

    @Test
    void ownPhotoContentBeforeRevealReturns403WithoutReadingFile() throws Exception {
        Fixture fixture = new Fixture();
        fixture.hiddenPhotoAs(2);
        HttpServletRequest request = fixture.request("GET", "/photos/501/content", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(2, "USUARIO"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        verify(response).setStatus(403);
        assertError(fixture.responseBody(), "PHOTOS_NOT_REVEALED");
        verify(fixture.storage, never()).read(any());
    }

    @Test
    void adminPhotoContentBeforeRevealAlsoReturns403() throws Exception {
        Fixture fixture = new Fixture();
        fixture.hiddenPhotoAs(2);
        when(fixture.users.findById(1L)).thenReturn(Optional.of(fixture.user(1, UserRole.ADMIN, false)));
        HttpServletRequest request = fixture.request("GET", "/photos/501/content", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(1, "ADMIN"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        verify(response).setStatus(403);
        assertError(fixture.responseBody(), "PHOTOS_NOT_REVEALED");
        verify(fixture.storage, never()).read(any());
    }

    @Test
    void exhaustedPhotoQuotaReturns409() throws Exception {
        Fixture fixture = new Fixture();
        fixture.stubCapture(1, 1);
        HttpServletRequest request = fixture.request("POST", "/events/100/photos", null);
        Part part = mock(Part.class);
        byte[] image = validPng();
        when(part.getSize()).thenReturn((long) image.length);
        when(part.getInputStream()).thenReturn(new ByteArrayInputStream(image));
        when(request.getPart("image")).thenReturn(part);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(2, "USUARIO"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        verify(response).setStatus(409);
        assertError(fixture.responseBody(), "PHOTO_LIMIT_REACHED");
        verify(fixture.storage, never()).store(any());
    }

    @Test
    void malformedImageContentReturns400() throws Exception {
        Fixture fixture = new Fixture();
        fixture.stubCapture(3, 0);
        HttpServletRequest request = fixture.request("POST", "/events/100/photos", null);
        Part part = mock(Part.class);
        byte[] malformedImage = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0x01};
        when(part.getSize()).thenReturn((long) malformedImage.length);
        when(part.getInputStream()).thenReturn(new ByteArrayInputStream(malformedImage));
        when(request.getPart("image")).thenReturn(part);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(2, "USUARIO"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        verify(response).setStatus(400);
        assertError(fixture.responseBody(), "INVALID_INPUT");
        verify(fixture.storage, never()).store(any());
    }

    @Test
    void successfulCaptureResponseContainsOnlyShotNumberAndRemainingCount() throws Exception {
        Fixture fixture = new Fixture();
        fixture.stubCapture(3, 0);
        when(fixture.photos.create(any(Photo.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(fixture.participants.update(any(Participant.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(fixture.storage.store(any())).thenReturn(new StoredPhoto("private/secret.jpg", "image/jpeg"));
        HttpServletRequest request = fixture.request("POST", "/events/100/photos", null);
        Part part = mock(Part.class);
        byte[] image = validPng();
        when(part.getSize()).thenReturn((long) image.length);
        when(part.getInputStream()).thenReturn(new ByteArrayInputStream(image));
        when(request.getPart("image")).thenReturn(part);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(2, "USUARIO"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        verify(response).setStatus(201);
        JsonNode body = ApiJson.mapper().readTree(fixture.responseBody());
        assertEquals(2, body.size());
        assertEquals(1, body.get("shotNumber").intValue());
        assertEquals(2, body.get("remainingPhotos").intValue());
        assertFalse(fixture.responseBody().contains("private/secret.jpg"));
    }

    private static void assertError(String body, String expectedCode) throws Exception {
        JsonNode error = ApiJson.mapper().readTree(body);
        assertEquals(2, error.size());
        assertEquals(expectedCode, error.get("code").textValue());
        assertFalse(error.get("message").textValue().isBlank());
    }

    @Test
    void avatarUploadValidatesFormatSizeAndReturnsPrivateDto() throws Exception {
        Fixture fixture = new Fixture();
        HttpServletRequest request = fixture.request("POST", "/me/avatar", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(2, "USUARIO"));
        Part part = mock(Part.class);
        when(request.getPart("image")).thenReturn(part);
        byte[] image = validPng();
        when(part.getSize()).thenReturn((long) image.length);
        when(part.getInputStream()).thenReturn(new ByteArrayInputStream(new byte[image.length]));
        HttpServletResponse response = fixture.response();
        fixture.servlet.service(request, response);
        verify(response).setStatus(400);

        when(part.getSize()).thenReturn(2L * 1024 * 1024 + 1);
        response = fixture.response();
        fixture.servlet.service(request, response);
        verify(response).setStatus(400);

        when(part.getSize()).thenReturn((long) image.length);
        when(part.getInputStream()).thenReturn(new ByteArrayInputStream(image));
        User user = fixture.user(2, UserRole.USUARIO, false);
        User withAvatar = new User(user.id(), user.name(), user.email(), user.passwordHash(), user.bio(), user.role(),
                user.blocked(), user.showNameOnPhotos(), user.appNotifications(), user.createdAt(), "photos/secret.png");
        when(fixture.users.findByIdForUpdate(2)).thenReturn(Optional.of(user));
        when(fixture.users.findById(2L)).thenReturn(Optional.of(withAvatar));
        when(fixture.storage.store(any())).thenReturn(new StoredPhoto("photos/secret.png", "image/png"));
        response = fixture.response();
        fixture.servlet.service(request, response);
        verify(response).setStatus(200);
        assertEquals(true, ApiJson.mapper().readTree(fixture.responseBody()).get("hasAvatar").asBoolean());
        assertFalse(fixture.responseBody().contains("secret.png"));
        verify(fixture.users).updateAvatar(2, "photos/secret.png");
    }

    @Test
    void avatarMissingReturns404() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.user(2, UserRole.USUARIO, false)));
        HttpServletRequest request = fixture.request("GET", "/users/2/avatar", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(2, "USUARIO"));
        HttpServletResponse response = fixture.response();
        fixture.servlet.service(request, response);
        verify(response).setStatus(404);
    }

    @Test
    void avatarRoutesRequireSession() throws Exception {
        Fixture fixture = new Fixture();
        AuthenticationFilter filter = new AuthenticationFilter();
        FilterConfig config = mock(FilterConfig.class);
        ServletContext context = mock(ServletContext.class);
        when(config.getServletContext()).thenReturn(context);
        when(context.getAttribute(ApplicationServices.class.getName())).thenReturn(fixture.services);
        filter.init(config);
        for (String path : List.of("/me/avatar", "/users/2/avatar")) {
            HttpServletRequest request = fixture.request("GET", path, null);
            HttpServletResponse response = fixture.response();
            FilterChain chain = mock(FilterChain.class);
            filter.doFilter(request, response, chain);
            verify(response).setStatus(401);
            verify(chain, never()).doFilter(any(), any());
        }
    }

    @Test
    void avatarReadReturnsImageWithoutExposingPath() throws Exception {
        Fixture fixture = new Fixture();
        User user = fixture.user(2, UserRole.USUARIO, false);
        User withAvatar = new User(user.id(), user.name(), user.email(), user.passwordHash(), user.bio(), user.role(),
                user.blocked(), user.showNameOnPhotos(), user.appNotifications(), user.createdAt(), "photos/secret.png");
        when(fixture.users.findById(2L)).thenReturn(Optional.of(withAvatar));
        byte[] image = validPng();
        when(fixture.storage.read("photos/secret.png")).thenReturn(new PhotoContent("image/png", image));
        HttpServletRequest request = fixture.request("GET", "/users/2/avatar", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(2, "USUARIO"));
        HttpServletResponse response = fixture.response();
        jakarta.servlet.ServletOutputStream output = mock(jakarta.servlet.ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(output);
        fixture.servlet.service(request, response);
        verify(response).setStatus(200);
        verify(response).setContentType("image/png");
        verify(response).setHeader("X-Content-Type-Options", "nosniff");
        verify(output).write(image);
    }

    @Test
    void winningPhotosEndpointReturnsSafeJsonForTheAuthenticatedUser() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.user(2, UserRole.USUARIO, false)));
        when(fixture.participants.findAll()).thenReturn(List.of(
                new Participant(100, 2, ParticipantStatus.ACTIVO, 1, NOW)));
        when(fixture.events.findById(100L)).thenReturn(Optional.of(new Event(100, 1, 1, "Fiesta",
                NOW.minusDays(1), NOW, 10, "INVITATION_SECRET")));
        when(fixture.users.findById(3L)).thenReturn(Optional.of(new User(3, "Oculto", "hidden@example.com",
                "unused", null, UserRole.USUARIO, false, false, true, NOW)));
        when(fixture.photos.findByEventId(100L)).thenReturn(List.of(
                new Photo(501, 100, 2, null, 1, "private/secret.jpg", NOW, false),
                new Photo(502, 100, 3, null, 1, "private/other.jpg", NOW, false)));
        when(fixture.votes.findByEventId(100L)).thenReturn(List.of(new Vote(100, 1, 501, NOW),
                new Vote(100, 2, 502, NOW)));
        HttpServletRequest request = fixture.request("GET", "/me/winning-photos", null);
        when(request.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE)).thenReturn(fixture.userDto(2, "USUARIO"));
        HttpServletResponse response = fixture.response();

        fixture.servlet.service(request, response);

        verify(response).setStatus(200);
        JsonNode photo = ApiJson.mapper().readTree(fixture.responseBody()).get(0);
        Set<String> fields = new HashSet<>();
        photo.fieldNames().forEachRemaining(fields::add);
        assertEquals(Set.of("photoId", "eventId", "eventName", "authorId", "authorName", "votes", "takenAt", "mine"), fields);
        assertEquals(501, photo.get("photoId").asLong());
        assertEquals(100, photo.get("eventId").asLong());
        assertEquals(2, photo.get("authorId").asLong());
        assertEquals("Test", photo.get("authorName").asText());
        assertEquals(true, photo.get("mine").asBoolean());
        assertEquals("2026-06-01T12:00:00Z", photo.get("takenAt").asText());
        assertEquals("Fiesta", photo.get("eventName").asText());
        assertEquals(1, photo.get("votes").asInt());
        JsonNode other = ApiJson.mapper().readTree(fixture.responseBody()).get(1);
        assertEquals(502, other.get("photoId").asLong());
        assertEquals(3, other.get("authorId").asLong());
        assertEquals(false, other.get("mine").asBoolean());
        assertEquals(true, other.has("authorName"));
        assertEquals(true, other.get("authorName").isNull());
        Set<String> otherFields = new HashSet<>();
        other.fieldNames().forEachRemaining(otherFields::add);
        assertEquals(fields, otherFields);
        assertFalse(fixture.responseBody().contains("secret"));
        assertFalse(fixture.responseBody().contains("INVITATION_SECRET"));
        assertFalse(photo.has("storagePath"));
    }

    private static byte[] validPng() throws IOException {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private final class Fixture {
        private final UserDao users = mock(UserDao.class);
        private final EventTypeDao eventTypes = mock(EventTypeDao.class);
        private final EventDao events = mock(EventDao.class);
        private final ParticipantDao participants = mock(ParticipantDao.class);
        private final ChallengeDao challenges = mock(ChallengeDao.class);
        private final PhotoDao photos = mock(PhotoDao.class);
        private final VoteDao votes = mock(VoteDao.class);
        private final ReportDao reports = mock(ReportDao.class);
        private final PhotoStorage storage = mock(PhotoStorage.class);
        private final DaoContext daos = new DaoContext(users, eventTypes, events, participants, challenges, photos,
                votes, reports);
        private final TransactionManager transactions = new ImmediateTransactionManager(daos);
        private final ApplicationServices services = new ApplicationServices(null,
                new AuthService(transactions, CLOCK), new AccountService(transactions, storage, CLOCK),
                new EventTypeService(transactions), new EventService(transactions, storage, CLOCK),
                new PhotoService(transactions, storage, CLOCK), new VoteService(transactions, CLOCK),
                new ChallengeService(transactions, CLOCK), new AdminService(transactions, storage, CLOCK));
        private final ApiServlet servlet = new ApiServlet(services);
        private StringWriter responseBody;

        private User user(long id, UserRole role, boolean blocked) {
            return new User(id, "Test", "test@example.com", "unused", null, role, blocked,
                    true, true, NOW.minusDays(1));
        }

        private UserDto userDto(long id, String role) {
            return new UserDto(id, "Test", "test@example.com", null, role, false, true, true,
                    NOW.minusDays(1), false);
        }

        private HttpServletResponse response() throws IOException {
            HttpServletResponse response = mock(HttpServletResponse.class);
            responseBody = new StringWriter();
            when(response.getWriter()).thenReturn(new PrintWriter(responseBody));
            return response;
        }

        private String responseBody() {
            return responseBody.toString();
        }

        private HttpServletRequest request(String method, String path, String json) throws IOException {
            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getMethod()).thenReturn(method);
            when(request.getPathInfo()).thenReturn(path);
            if (json != null) {
                when(request.getInputStream()).thenReturn(new TestInputStream(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            }
            return request;
        }

        private void hiddenPhotoAs(long ownerId) {
            when(photos.findById(501L)).thenReturn(Optional.of(new Photo(501, 100, ownerId, null, 1,
                    "private/hidden.jpg", NOW.minusHours(1), false)));
            when(events.findById(100L)).thenReturn(Optional.of(new Event(100, 1, ownerId, "Hidden",
                    NOW.minusHours(1), NOW.plusDays(1), 10, "HIDDEN1")));
            when(users.findById(ownerId)).thenReturn(Optional.of(user(ownerId, UserRole.USUARIO, false)));
            when(participants.findById(new ParticipantId(100, ownerId))).thenReturn(Optional.of(
                    new Participant(100, ownerId, ParticipantStatus.ACTIVO, 1, NOW.minusDays(1))));
        }

        private void stubCapture(int maxPhotos, int shotsTaken) {
            when(events.findByIdForUpdate(100L)).thenReturn(Optional.of(new Event(100, 1, 1, "Active",
                    NOW.minusHours(1), NOW.plusDays(1), maxPhotos, "ACTIVE1")));
            when(users.findById(2L)).thenReturn(Optional.of(user(2, UserRole.USUARIO, false)));
            when(participants.findByIdForUpdate(new ParticipantId(100, 2))).thenReturn(Optional.of(
                    new Participant(100, 2, ParticipantStatus.ACTIVO, shotsTaken, NOW.minusDays(1))));
        }
    }

    private record ImmediateTransactionManager(DaoContext daos) implements TransactionManager {
        @Override
        public <T> T execute(Function<DaoContext, T> operation) {
            return operation.apply(daos);
        }
    }

    private static final class TestInputStream extends ServletInputStream {
        private final ByteArrayInputStream input;

        private TestInputStream(byte[] content) {
            input = new ByteArrayInputStream(content);
        }

        @Override
        public int read() {
            return input.read();
        }

        @Override
        public boolean isFinished() {
            return input.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
        }
    }
}
