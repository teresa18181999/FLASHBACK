package com.flashback.dao.jdbc;

import com.flashback.dao.ChallengeDao;
import com.flashback.dao.EventDao;
import com.flashback.dao.EventTypeDao;
import com.flashback.dao.ParticipantDao;
import com.flashback.dao.PhotoDao;
import com.flashback.dao.ReportDao;
import com.flashback.dao.UserDao;
import com.flashback.dao.VoteDao;
import com.flashback.exception.DataAccessException;
import com.flashback.exception.DuplicateKeyException;
import com.flashback.exception.EntityNotFoundException;
import com.flashback.model.Challenge;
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
import com.flashback.model.VoteId;
import org.h2.tools.RunScript;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdbcDaoIntegrationTest {
    private Connection connection;
    private UserDao userDao;
    private EventTypeDao eventTypeDao;
    private EventDao eventDao;
    private ParticipantDao participantDao;
    private ChallengeDao challengeDao;
    private PhotoDao photoDao;
    private VoteDao voteDao;
    private ReportDao reportDao;

    @BeforeEach
    void setUp() throws Exception {
        String databaseName = "flashback_" + UUID.randomUUID().toString().replace("-", "");
        connection = DriverManager.getConnection(
                "jdbc:h2:mem:" + databaseName + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE",
                "sa",
                ""
        );
        InputStream schema = getClass().getResourceAsStream("/h2-schema.sql");
        assertNotNull(schema);
        try (schema; InputStreamReader schemaReader = new InputStreamReader(schema, StandardCharsets.UTF_8)) {
            RunScript.execute(connection, schemaReader);
        }

        userDao = new JdbcUserDao(connection);
        eventTypeDao = new JdbcEventTypeDao(connection);
        eventDao = new JdbcEventDao(connection);
        participantDao = new JdbcParticipantDao(connection);
        challengeDao = new JdbcChallengeDao(connection);
        photoDao = new JdbcPhotoDao(connection);
        voteDao = new JdbcVoteDao(connection);
        reportDao = new JdbcReportDao(connection);
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (connection != null && !connection.isClosed()) {
            connection.close();
        }
    }

    @Test
    void userAndEventTypeDaosSupportCrudAndRejectDuplicates() {
        User user = userDao.create(createUser("teresa@example.test", "Teresa"));
        assertTrue(user.id() > 0);
        assertEquals(Optional.of(user), userDao.findById(user.id()));
        assertEquals(Optional.of(user), userDao.findByEmail(user.email()));
        assertEquals(1, userDao.findAll().size());

        User updatedUser = new User(user.id(), "Teresa Pedrero", user.email(), user.passwordHash(),
                "Bio", user.role(), false, true, true, user.createdAt());
        assertEquals(updatedUser, userDao.update(updatedUser));
        assertThrows(DuplicateKeyException.class, () -> userDao.create(createUser(user.email(), "Duplicado")));
        assertThrows(EntityNotFoundException.class, () -> userDao.update(new User(999, "No existe",
                "missing@example.test", "hash", null, UserRole.USUARIO, false, true, true, null)));
        assertTrue(userDao.deleteById(user.id()));
        assertFalse(userDao.deleteById(user.id()));

        EventType eventType = eventTypeDao.create(new EventType(0, "Viaje"));
        assertTrue(eventType.id() > 0);
        assertEquals(Optional.of(eventType), eventTypeDao.findById(eventType.id()));
        assertEquals(1, eventTypeDao.findAll().size());
        EventType updatedType = new EventType(eventType.id(), "Aventura");
        assertEquals(updatedType, eventTypeDao.update(updatedType));
        assertThrows(DuplicateKeyException.class, () -> eventTypeDao.create(new EventType(0, "Aventura")));
        assertTrue(eventTypeDao.deleteById(eventType.id()));
    }

    @Test
    void eventParticipantAndChallengeDaosSupportCrudAndForeignKeys() {
        User host = userDao.create(createUser("host@example.test", "Host"));
        EventType type = eventTypeDao.create(new EventType(0, "Viaje"));
        Event event = eventDao.create(createEvent(type.id(), host.id(), "TRIP001"));
        assertTrue(event.id() > 0);
        assertEquals(Optional.of(event), eventDao.findById(event.id()));
        assertEquals(Optional.of(event), eventDao.findByInvitationCode(event.invitationCode()));
        assertEquals(1, eventDao.findAll().size());

        Event updatedEvent = new Event(event.id(), event.typeId(), event.hostId(), "Escapada",
                event.startsAt(), event.revealsAt(), event.maxPhotos(), "TRIP002");
        assertEquals(updatedEvent, eventDao.update(updatedEvent));
        assertThrows(DataAccessException.class,
                () -> eventDao.create(createEvent(999, host.id(), "BAD0001")));

        Participant participant = createParticipant(event.id(), host.id());
        assertEquals(participant, participantDao.create(participant));
        ParticipantId participantId = new ParticipantId(event.id(), host.id());
        assertEquals(Optional.of(participant), participantDao.findById(participantId));
        assertEquals(1, participantDao.findByEventId(event.id()).size());
        assertEquals(1, participantDao.findAll().size());
        assertThrows(DuplicateKeyException.class, () -> participantDao.create(participant));
        Participant updatedParticipant = new Participant(event.id(), host.id(), ParticipantStatus.EXPULSADO,
                2, participant.joinedAt());
        assertEquals(updatedParticipant, participantDao.update(updatedParticipant));

        Challenge challenge = challengeDao.create(new Challenge(0, event.id(), "El mejor paisaje"));
        assertTrue(challenge.id() > 0);
        assertEquals(1, challengeDao.findByEventId(event.id()).size());
        assertEquals(1, challengeDao.findAll().size());
        Challenge updatedChallenge = new Challenge(challenge.id(), event.id(), "Paisaje favorito");
        assertEquals(updatedChallenge, challengeDao.update(updatedChallenge));
        assertTrue(challengeDao.deleteById(challenge.id()));
        assertTrue(participantDao.deleteById(participantId));
        assertTrue(eventDao.deleteById(event.id()));
    }

    @Test
    void photoVoteAndReportDaosSupportCrudAndCompositeConstraints() {
        User host = userDao.create(createUser("host@example.test", "Host"));
        User voter = userDao.create(createUser("voter@example.test", "Voter"));
        EventType type = eventTypeDao.create(new EventType(0, "Cumple"));
        Event event = eventDao.create(createEvent(type.id(), host.id(), "BIRTH01"));
        participantDao.create(createParticipant(event.id(), host.id()));
        participantDao.create(createParticipant(event.id(), voter.id()));
        Challenge challenge = challengeDao.create(new Challenge(0, event.id(), "El brindis"));
        LocalDateTime takenAt = LocalDateTime.of(2026, 1, 2, 12, 0);
        Photo photo = photoDao.create(new Photo(0, event.id(), host.id(), challenge.id(), 1,
                "seed-photos/sample.svg", takenAt, false));
        Photo secondPhoto = photoDao.create(new Photo(0, event.id(), voter.id(), null, 1,
                "seed-photos/second.svg", takenAt.plusMinutes(1), false));

        assertEquals(Optional.of(photo), photoDao.findById(photo.id()));
        assertEquals(2, photoDao.findByEventId(event.id()).size());
        assertEquals(2, photoDao.findAll().size());
        assertNull(secondPhoto.challengeId());
        Photo withdrawnPhoto = new Photo(photo.id(), photo.eventId(), photo.userId(), photo.challengeId(),
                photo.shotNumber(), photo.storagePath(), photo.takenAt(), true);
        assertEquals(withdrawnPhoto, photoDao.update(withdrawnPhoto));

        Vote vote = new Vote(event.id(), voter.id(), photo.id(), takenAt.plusHours(1));
        assertEquals(vote, voteDao.create(vote));
        VoteId voteId = new VoteId(event.id(), voter.id());
        assertEquals(Optional.of(vote), voteDao.findById(voteId));
        assertEquals(1, voteDao.findByEventId(event.id()).size());
        assertEquals(1, voteDao.findAll().size());
        assertThrows(DuplicateKeyException.class, () -> voteDao.create(vote));
        Vote updatedVote = new Vote(event.id(), voter.id(), secondPhoto.id(), vote.castAt());
        assertEquals(updatedVote, voteDao.update(updatedVote));

        Report report = reportDao.create(new Report(0, photo.id(), voter.id(), "Revisar imagen",
                ReportStatus.PENDIENTE, takenAt.plusHours(2)));
        assertTrue(report.id() > 0);
        assertEquals(1, reportDao.findByStatus(ReportStatus.PENDIENTE).size());
        assertEquals(1, reportDao.findAll().size());
        Report resolvedReport = new Report(report.id(), report.photoId(), report.userId(), report.reason(),
                ReportStatus.RESUELTO, report.createdAt());
        assertEquals(resolvedReport, reportDao.update(resolvedReport));
        assertTrue(reportDao.deleteById(report.id()));
        assertTrue(voteDao.deleteById(voteId));
        assertTrue(photoDao.deleteById(photo.id()));
        assertTrue(photoDao.deleteById(secondPhoto.id()));
    }

    @Test
    void daoOperationsUseTheCallerTransactionAndDoNotCloseItsConnection() throws SQLException {
        connection.setAutoCommit(false);
        User user = userDao.create(createUser("rollback@example.test", "Rollback"));
        EventType type = eventTypeDao.create(new EventType(0, "Viaje"));
        Event event = eventDao.create(createEvent(type.id(), user.id(), "ROLL001"));
        assertTrue(userDao.findById(user.id()).isPresent());
        assertTrue(eventDao.findById(event.id()).isPresent());

        connection.rollback();

        assertTrue(userDao.findByEmail(user.email()).isEmpty());
        assertTrue(eventTypeDao.findAll().isEmpty());
        assertTrue(eventDao.findById(event.id()).isEmpty());
        assertFalse(connection.isClosed());
        connection.setAutoCommit(true);
    }

    private static User createUser(String email, String name) {
        return new User(0, name, email, "test-hash", null, UserRole.USUARIO,
                false, true, true, null);
    }

    private static Event createEvent(long typeId, long hostId, String invitationCode) {
        return new Event(0, typeId, hostId, "Evento de prueba",
                LocalDateTime.of(2026, 1, 1, 10, 0),
                LocalDateTime.of(2026, 1, 2, 10, 0), 10, invitationCode);
    }

    private static Participant createParticipant(long eventId, long userId) {
        return new Participant(eventId, userId, ParticipantStatus.ACTIVO, 0,
                LocalDateTime.of(2026, 1, 1, 10, 0));
    }
}