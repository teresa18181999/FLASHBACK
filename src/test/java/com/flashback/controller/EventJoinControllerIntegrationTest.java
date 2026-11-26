package com.flashback.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.flashback.config.ApplicationServices;
import com.flashback.dao.jdbc.JdbcEventDao;
import com.flashback.dao.jdbc.JdbcEventTypeDao;
import com.flashback.dao.jdbc.JdbcParticipantDao;
import com.flashback.dao.jdbc.JdbcUserDao;
import com.flashback.filter.AuthenticationFilter;
import com.flashback.model.Event;
import com.flashback.model.EventType;
import com.flashback.model.Participant;
import com.flashback.model.ParticipantStatus;
import com.flashback.model.User;
import com.flashback.model.UserRole;
import com.flashback.service.AccountService;
import com.flashback.service.AdminService;
import com.flashback.service.AuthService;
import com.flashback.service.ChallengeService;
import com.flashback.service.EventService;
import com.flashback.service.EventTypeService;
import com.flashback.service.JdbcTransactionManager;
import com.flashback.service.PhotoService;
import com.flashback.service.VoteService;
import com.flashback.storage.PhotoStorage;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.h2.tools.RunScript;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EventJoinControllerIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 1, 12, 0);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    private static final String INVITATION_CODE = "8T4NJ06";

    private String jdbcUrl;
    private long hostId;
    private long memberId;
    private long eventId;
    private ApiServlet servlet;
    private AuthenticationFilter authenticationFilter;

    @BeforeEach
    void setUp() throws Exception {
        String databaseName = "flashback_join_" + UUID.randomUUID().toString().replace("-", "");
        jdbcUrl = "jdbc:h2:mem:" + databaseName + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        try (Connection connection = DriverManager.getConnection(jdbcUrl, "sa", "")) {
            try (InputStream schema = getClass().getResourceAsStream("/h2-schema.sql");
                 InputStreamReader reader = new InputStreamReader(schema, StandardCharsets.UTF_8)) {
                RunScript.execute(connection, reader);
            }
            JdbcUserDao users = new JdbcUserDao(connection);
            User host = users.create(user("host@example.test", "Host Teresa"));
            User member = users.create(user("member@example.test", "Member Lucía"));
            hostId = host.id();
            memberId = member.id();
            EventType type = new JdbcEventTypeDao(connection).create(new EventType(0, "Viaje"));
            Event event = new JdbcEventDao(connection).create(new Event(0, type.id(), hostId,
                    "Escapada", NOW.minusDays(1), NOW.plusDays(2), 10, INVITATION_CODE));
            eventId = event.id();
            new JdbcParticipantDao(connection).create(new Participant(eventId, hostId,
                    ParticipantStatus.ACTIVO, 0, NOW.minusDays(1)));
        }

        JdbcTransactionManager transactions = new JdbcTransactionManager(
                () -> DriverManager.getConnection(jdbcUrl, "sa", ""));
        PhotoStorage storage = mock(PhotoStorage.class);
        ApplicationServices services = new ApplicationServices(null,
                new AuthService(transactions, CLOCK), new AccountService(transactions, storage, CLOCK),
                new EventTypeService(transactions), new EventService(transactions, storage, CLOCK),
                new PhotoService(transactions, storage, CLOCK), new VoteService(transactions, CLOCK),
                new ChallengeService(transactions, CLOCK), new AdminService(transactions, storage, CLOCK));
        servlet = new ApiServlet(services);
        authenticationFilter = new AuthenticationFilter();
        FilterConfig filterConfig = mock(FilterConfig.class);
        ServletContext servletContext = mock(ServletContext.class);
        when(filterConfig.getServletContext()).thenReturn(servletContext);
        when(servletContext.getAttribute(ApplicationServices.class.getName())).thenReturn(services);
        authenticationFilter.init(filterConfig);
    }

    @AfterEach
    void tearDown() throws Exception {
        try (Connection connection = DriverManager.getConnection(jdbcUrl, "sa", "");
             var statement = connection.createStatement()) {
            statement.execute("SHUTDOWN");
        }
    }

    @Test
    void differentUserJoinsValidCodeAndAppearsInParticipantList() throws Exception {
        ApiResponse joined = invoke("POST", "/events/join", memberId,
                "{\"code\":\"" + INVITATION_CODE + "\",\"expectedUserId\":" + memberId + "}");

        assertEquals(200, joined.status());
        assertEquals("Escapada", ApiJson.mapper().readTree(joined.body()).get("name").textValue());

        ApiResponse participants = invoke("GET", "/events/" + eventId + "/participants", memberId, null);
        assertEquals(200, participants.status());
        JsonNode rows = ApiJson.mapper().readTree(participants.body());
        assertEquals(2, rows.size());
        assertEquals(hostId, rows.get(0).get("userId").longValue());
        assertEquals(memberId, rows.get(1).get("userId").longValue());
        assertEquals("Member Lucía", rows.get(1).get("name").textValue());
    }

    @Test
    void sameUserRepeatingJoinGets409AlreadyParticipating() throws Exception {
        ApiResponse first = invoke("POST", "/events/join", memberId,
                "{\"code\":\"" + INVITATION_CODE + "\",\"expectedUserId\":" + memberId + "}");
        ApiResponse repeated = invoke("POST", "/events/join", memberId,
                "{\"code\":\"" + INVITATION_CODE + "\",\"expectedUserId\":" + memberId + "}");

        assertEquals(200, first.status());
        assertEquals(409, repeated.status());
        JsonNode error = ApiJson.mapper().readTree(repeated.body());
        assertEquals("ALREADY_PARTICIPATING", error.get("code").textValue());
        assertEquals("Ya participas en este evento.", error.get("message").textValue());
        ApiResponse participants = invoke("GET", "/events/" + eventId + "/participants", memberId, null);
        assertEquals(2, ApiJson.mapper().readTree(participants.body()).size());
    }

    @Test
    void hostJoiningOwnEventGets409AlreadyParticipating() throws Exception {
        ApiResponse response = invoke("POST", "/events/join", hostId,
                "{\"code\":\"" + INVITATION_CODE + "\",\"expectedUserId\":" + hostId + "}");

        assertEquals(409, response.status());
        JsonNode error = ApiJson.mapper().readTree(response.body());
        assertEquals("ALREADY_PARTICIPATING", error.get("code").textValue());
        assertEquals("Ya participas en este evento.", error.get("message").textValue());
    }

    @Test
    void mismatchedVisibleUserDoesNotJoinUsingAnotherSession() throws Exception {
        ApiResponse response = invoke("POST", "/events/join", memberId,
                "{\"code\":\"" + INVITATION_CODE + "\",\"expectedUserId\":" + hostId + "}");

        assertEquals(409, response.status());
        JsonNode error = ApiJson.mapper().readTree(response.body());
        assertEquals("SESSION_CHANGED", error.get("code").textValue());
        assertTrue(error.get("message").textValue().contains("sesión"));
        ApiResponse participants = invoke("GET", "/events/" + eventId + "/participants", hostId, null);
        assertEquals(1, ApiJson.mapper().readTree(participants.body()).size());
    }

    private ApiResponse invoke(String method, String path, long sessionUserId, String json) throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(method);
        when(request.getPathInfo()).thenReturn(path);
        HttpSession session = mock(HttpSession.class);
        when(request.getSession(false)).thenReturn(session);
        when(session.getAttribute(AuthenticationFilter.USER_ID_ATTRIBUTE)).thenReturn(sessionUserId);
        Map<String, Object> attributes = new HashMap<>();
        when(request.getAttribute(anyString())).thenAnswer(invocation -> attributes.get(invocation.getArgument(0)));
        doAnswer(invocation -> {
            attributes.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(request).setAttribute(anyString(), any());
        if (json != null) {
            when(request.getInputStream()).thenReturn(new TestInputStream(json.getBytes(StandardCharsets.UTF_8)));
        }

        HttpServletResponse response = mock(HttpServletResponse.class);
        AtomicInteger status = new AtomicInteger(200);
        doAnswer(invocation -> {
            status.set(invocation.getArgument(0));
            return null;
        }).when(response).setStatus(any(Integer.class));
        StringWriter body = new StringWriter();
        PrintWriter writer = new PrintWriter(body);
        when(response.getWriter()).thenReturn(writer);

        FilterChain chain = (filteredRequest, filteredResponse) -> servlet.service(
                (HttpServletRequest) filteredRequest, (HttpServletResponse) filteredResponse);
        authenticationFilter.doFilter(request, response, chain);
        writer.flush();
        return new ApiResponse(status.get(), body.toString());
    }

    private static User user(String email, String name) {
        return new User(0, name, email, "x".repeat(60), null, UserRole.USUARIO, false,
                true, true, NOW.minusDays(3));
    }

    private record ApiResponse(int status, String body) {
    }

    private static final class TestInputStream extends ServletInputStream {
        private final ByteArrayInputStream input;

        private TestInputStream(byte[] content) {
            input = new ByteArrayInputStream(content);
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

        @Override
        public int read() {
            return input.read();
        }
    }
}