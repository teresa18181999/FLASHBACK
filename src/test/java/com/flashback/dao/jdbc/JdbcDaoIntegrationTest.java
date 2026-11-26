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
    void userNameRoundTripsUnicodeThroughDatabase() {
        User user = userDao.create(createUser("lucia@example.test", "Lucía Núñez 📷"));
        assertEquals("Lucía Núñez 📷", userDao.findById(user.id()).orElseThrow().name());
    }

    @Test
    void userDaoSupportsCompleteCrudAndRejectsDuplicateAndMissingUsers() {
        User user = userDao.create(createUser("teresa@example.test", "Teresa"));
        assertTrue(user.id() > 0);
        assertEquals(Optional.of(user), userDao.findById(user.id()));
        assertEquals(Optional.of(user), userDao.findByEmail(user.email()));
        assertEquals(1, userDao.findAll().size());
        assertTrue(userDao.findById(999L).isEmpty());
        assertTrue(userDao.findByEmail("missing@example.test").isEmpty());

        User updatedUser = new User(user.id(), "Teresa Pedrero", user.email(), user.passwordHash(),
                "Bio", user.role(), false, true, true, user.createdAt());
        assertEquals(updatedUser, userDao.update(updatedUser));
        assertEquals(Optional.of(updatedUser), userDao.findById(user.id()));
        assertThrows(DuplicateKeyException.class, () -> userDao.create(createUser(user.email(), "Duplicada")));
        assertThrows(EntityNotFoundException.class, () -> userDao.update(new User(999, "No existe",
                "missing@example.test", "hash", null, UserRole.USUARIO, false, true, true, null)));

        assertTrue(userDao.deleteById(user.id()));
        assertTrue(userDao.findById(user.id()).isEmpty());
        assertFalse(userDao.deleteById(user.id()));
    }

    @Test
    void eventTypeDaoSupportsCompleteCrudAndRejectsDuplicateAndMissingTypes() {
        EventType type = eventTypeDao.create(new EventType(0, "Viaje"));
        assertTrue(type.id() > 0);
        assertEquals(Optional.of(type), eventTypeDao.findById(type.id()));
        assertEquals(1, eventTypeDao.findAll().size());
        assertTrue(eventTypeDao.findById(999L).isEmpty());

        EventType updatedType = new EventType(type.id(), "Aventura");
        assertEquals(updatedType, eventTypeDao.update(updatedType));
        assertEquals(Optional.of(updatedType), eventTypeDao.findById(type.id()));
        assertThrows(DuplicateKeyException.class, () -> eventTypeDao.create(new EventType(0, "Aventura")));
        assertThrows(EntityNotFoundException.class,
                () -> eventTypeDao.update(new EventType(999, "Inexistente")));

        assertTrue(eventTypeDao.deleteById(type.id()));
        assertTrue(eventTypeDao.findById(type.id()).isEmpty());
        assertFalse(eventTypeDao.deleteById(type.id()));
    }

    @Test
    void eventDaoSupportsCompleteCrudAndChecksUniqueCodeAndForeignKeys() {
        User host = userDao.create(createUser("host@example.test", "Host"));
        EventType type = eventTypeDao.create(new EventType(0, "Viaje"));
        Event event = eventDao.create(createEvent(type.id(), host.id(), "EVENT01"));
        assertTrue(event.id() > 0);
        assertEquals(Optional.of(event), eventDao.findById(event.id()));
        assertEquals(Optional.of(event), eventDao.findByInvitationCode(event.invitationCode()));
        assertEquals(1, eventDao.findAll().size());
        assertTrue(eventDao.findById(999L).isEmpty());
        assertTrue(eventDao.findByInvitationCode("MISSING").isEmpty());

        Event updatedEvent = new Event(event.id(), event.typeId(), event.hostId(), "Escapada",
                event.startsAt(), event.revealsAt(), event.maxPhotos(), "EVENT02");
        assertEquals(updatedEvent, eventDao.update(updatedEvent));
        assertEquals(Optional.of(updatedEvent), eventDao.findById(event.id()));
        assertTrue(eventDao.findByInvitationCode("EVENT01").isEmpty());
        assertEquals(Optional.of(updatedEvent), eventDao.findByInvitationCode("EVENT02"));
        assertThrows(DuplicateKeyException.class,
                () -> eventDao.create(createEvent(type.id(), host.id(), "EVENT02")));
        assertThrows(DataAccessException.class,
                () -> eventDao.create(createEvent(999, host.id(), "BAD0001")));
        assertThrows(DataAccessException.class,
                () -> eventDao.create(createEvent(type.id(), 999, "BAD0002")));
        Event missingEvent = new Event(999, type.id(), host.id(), "No existe",
                LocalDateTime.of(2026, 1, 1, 10, 0), LocalDateTime.of(2026, 1, 2, 10, 0), 10, "BAD0003");
        assertThrows(EntityNotFoundException.class, () -> eventDao.update(missingEvent));

        assertTrue(eventDao.deleteById(event.id()));
        assertTrue(eventDao.findById(event.id()).isEmpty());
        assertFalse(eventDao.deleteById(event.id()));
    }

    @Test
    void participantDaoSupportsCompositeKeyCrudAndRejectsDuplicatesAndInvalidReferences() {
        User host = userDao.create(createUser("host@example.test", "Host"));
        EventType type = eventTypeDao.create(new EventType(0, "Viaje"));
        Event event = eventDao.create(createEvent(type.id(), host.id(), "PART001"));
        Participant participant = createParticipant(event.id(), host.id());
        ParticipantId participantId = new ParticipantId(event.id(), host.id());

        assertEquals(participant, participantDao.create(participant));
        assertEquals(Optional.of(participant), participantDao.findById(participantId));
        assertEquals(1, participantDao.findByEventId(event.id()).size());
        assertEquals(1, participantDao.findAll().size());
        assertTrue(participantDao.findById(new ParticipantId(999, 999)).isEmpty());
        assertTrue(participantDao.findByEventId(999).isEmpty());
        assertThrows(DuplicateKeyException.class, () -> participantDao.create(participant));
        assertThrows(DataAccessException.class,
                () -> participantDao.create(createParticipant(999, host.id())));
        assertThrows(DataAccessException.class,
                () -> participantDao.create(createParticipant(event.id(), 999)));

        Participant updatedParticipant = new Participant(event.id(), host.id(), ParticipantStatus.EXPULSADO,
                2, participant.joinedAt());
        assertEquals(updatedParticipant, participantDao.update(updatedParticipant));
        assertEquals(Optional.of(updatedParticipant), participantDao.findById(participantId));
        assertThrows(EntityNotFoundException.class,
                () -> participantDao.update(createParticipant(999, 999)));

        assertTrue(participantDao.deleteById(participantId));
        assertTrue(participantDao.findById(participantId).isEmpty());
        assertTrue(participantDao.findByEventId(event.id()).isEmpty());
        assertFalse(participantDao.deleteById(participantId));
    }

    @Test
    void challengeDaoSupportsCompleteCrudAndChecksEventForeignKey() {
        User host = userDao.create(createUser("host@example.test", "Host"));
        EventType type = eventTypeDao.create(new EventType(0, "Viaje"));
        Event event = eventDao.create(createEvent(type.id(), host.id(), "CHALL01"));
        assertTrue(challengeDao.findById(999L).isEmpty());
        assertTrue(challengeDao.findByEventId(999).isEmpty());
        assertThrows(DataAccessException.class, () -> challengeDao.create(new Challenge(0, 999, "Reto")));

        Challenge challenge = challengeDao.create(new Challenge(0, event.id(), "El mejor paisaje"));
        assertTrue(challenge.id() > 0);
        assertEquals(Optional.of(challenge), challengeDao.findById(challenge.id()));
        assertEquals(1, challengeDao.findByEventId(event.id()).size());
        assertEquals(1, challengeDao.findAll().size());

        Challenge updatedChallenge = new Challenge(challenge.id(), event.id(), "Paisaje favorito");
        assertEquals(updatedChallenge, challengeDao.update(updatedChallenge));
        assertEquals(Optional.of(updatedChallenge), challengeDao.findById(challenge.id()));
        assertThrows(EntityNotFoundException.class,
                () -> challengeDao.update(new Challenge(999, event.id(), "Inexistente")));

        assertTrue(challengeDao.deleteById(challenge.id()));
        assertTrue(challengeDao.findById(challenge.id()).isEmpty());
        assertTrue(challengeDao.findByEventId(event.id()).isEmpty());
        assertFalse(challengeDao.deleteById(challenge.id()));
    }

    @Test
    void photoDaoSupportsCompleteCrudAndChecksUniqueShotAndCompositeForeignKeys() {
        User host = userDao.create(createUser("host@example.test", "Host"));
        User participant = userDao.create(createUser("participant@example.test", "Participant"));
        EventType type = eventTypeDao.create(new EventType(0, "Viaje"));
        Event event = eventDao.create(createEvent(type.id(), host.id(), "PHOTO01"));
        Event otherEvent = eventDao.create(createEvent(type.id(), host.id(), "PHOTO02"));
        participantDao.create(createParticipant(event.id(), host.id()));
        participantDao.create(createParticipant(event.id(), participant.id()));
        participantDao.create(createParticipant(otherEvent.id(), host.id()));
        Challenge challenge = challengeDao.create(new Challenge(0, event.id(), "El mejor paisaje"));
        Challenge otherEventChallenge = challengeDao.create(new Challenge(0, otherEvent.id(), "Reto ajeno"));
        LocalDateTime takenAt = LocalDateTime.of(2026, 1, 2, 12, 0);
        Photo photo = photoDao.create(new Photo(0, event.id(), host.id(), challenge.id(), 1,
                "seed-photos/sample.svg", takenAt, false));
        Photo secondPhoto = photoDao.create(new Photo(0, event.id(), participant.id(), null, 1,
                "seed-photos/second.svg", takenAt.plusMinutes(1), false));

        assertTrue(photo.id() > 0);
        assertEquals(Optional.of(photo), photoDao.findById(photo.id()));
        assertEquals(2, photoDao.findByEventId(event.id()).size());
        assertEquals(2, photoDao.findAll().size());
        assertNull(secondPhoto.challengeId());
        assertTrue(photoDao.findById(999L).isEmpty());
        assertTrue(photoDao.findByEventId(999).isEmpty());
        assertThrows(DuplicateKeyException.class, () -> photoDao.create(new Photo(0, event.id(), host.id(),
                null, 1, "seed-photos/duplicate.svg", takenAt, false)));
        assertThrows(DataAccessException.class, () -> photoDao.create(new Photo(0, event.id(), 999,
                null, 2, "seed-photos/invalid-participant.svg", takenAt, false)));
        assertThrows(DataAccessException.class, () -> photoDao.create(new Photo(0, event.id(), host.id(),
                otherEventChallenge.id(), 2, "seed-photos/invalid-challenge.svg", takenAt, false)));

        Photo withdrawnPhoto = new Photo(photo.id(), photo.eventId(), photo.userId(), photo.challengeId(),
                photo.shotNumber(), photo.storagePath(), photo.takenAt(), true);
        assertEquals(withdrawnPhoto, photoDao.update(withdrawnPhoto));
        assertEquals(Optional.of(withdrawnPhoto), photoDao.findById(photo.id()));
        assertThrows(EntityNotFoundException.class, () -> photoDao.update(new Photo(999, event.id(), host.id(),
                null, 3, "seed-photos/missing.svg", takenAt, false)));

        assertTrue(photoDao.deleteById(photo.id()));
        assertTrue(photoDao.findById(photo.id()).isEmpty());
        assertEquals(1, photoDao.findByEventId(event.id()).size());
        assertTrue(photoDao.deleteById(secondPhoto.id()));
        assertTrue(photoDao.findByEventId(event.id()).isEmpty());
        assertFalse(photoDao.deleteById(secondPhoto.id()));
    }

    @Test
    void voteDaoSupportsCompositeKeyCrudAndRejectsDuplicatesAndInvalidReferences() {
        User host = userDao.create(createUser("host@example.test", "Host"));
        User voter = userDao.create(createUser("voter@example.test", "Voter"));
        EventType type = eventTypeDao.create(new EventType(0, "Cumple"));
        Event event = eventDao.create(createEvent(type.id(), host.id(), "VOTE001"));
        Event otherEvent = eventDao.create(createEvent(type.id(), host.id(), "VOTE002"));
        participantDao.create(createParticipant(event.id(), host.id()));
        participantDao.create(createParticipant(event.id(), voter.id()));
        participantDao.create(createParticipant(otherEvent.id(), host.id()));
        LocalDateTime takenAt = LocalDateTime.of(2026, 1, 2, 12, 0);
        Photo hostPhoto = photoDao.create(new Photo(0, event.id(), host.id(), null, 1,
                "seed-photos/host.svg", takenAt, false));
        Photo voterPhoto = photoDao.create(new Photo(0, event.id(), voter.id(), null, 1,
                "seed-photos/voter.svg", takenAt.plusMinutes(1), false));
        Photo otherEventPhoto = photoDao.create(new Photo(0, otherEvent.id(), host.id(), null, 1,
                "seed-photos/other-event.svg", takenAt.plusMinutes(2), false));
        VoteId voteId = new VoteId(event.id(), voter.id());
        LocalDateTime castAt = takenAt.plusHours(1);

        assertTrue(voteDao.findById(voteId).isEmpty());
        assertTrue(voteDao.findByEventId(999).isEmpty());
        assertThrows(DataAccessException.class,
                () -> voteDao.create(new Vote(event.id(), 999, hostPhoto.id(), castAt)));
        assertThrows(DataAccessException.class,
                () -> voteDao.create(new Vote(event.id(), voter.id(), otherEventPhoto.id(), castAt)));

        Vote vote = new Vote(event.id(), voter.id(), hostPhoto.id(), castAt);
        assertEquals(vote, voteDao.create(vote));
        assertEquals(Optional.of(vote), voteDao.findById(voteId));
        assertEquals(1, voteDao.findByEventId(event.id()).size());
        assertEquals(1, voteDao.findAll().size());
        assertThrows(DuplicateKeyException.class, () -> voteDao.create(vote));

        Vote updatedVote = new Vote(event.id(), voter.id(), voterPhoto.id(), castAt.plusMinutes(1));
        assertEquals(updatedVote, voteDao.update(updatedVote));
        assertEquals(Optional.of(updatedVote), voteDao.findById(voteId));
        assertThrows(EntityNotFoundException.class,
                () -> voteDao.update(new Vote(999, 999, hostPhoto.id(), castAt)));

        assertTrue(voteDao.deleteById(voteId));
        assertTrue(voteDao.findById(voteId).isEmpty());
        assertTrue(voteDao.findByEventId(event.id()).isEmpty());
        assertFalse(voteDao.deleteById(voteId));
    }

    @Test
    void reportDaoSupportsCompleteCrudAndRejectsDuplicateAndInvalidReferences() {
        User host = userDao.create(createUser("host@example.test", "Host"));
        User reporter = userDao.create(createUser("reporter@example.test", "Reporter"));
        EventType type = eventTypeDao.create(new EventType(0, "Cumple"));
        Event event = eventDao.create(createEvent(type.id(), host.id(), "REPORT1"));
        participantDao.create(createParticipant(event.id(), host.id()));
        participantDao.create(createParticipant(event.id(), reporter.id()));
        LocalDateTime takenAt = LocalDateTime.of(2026, 1, 2, 12, 0);
        Photo photo = photoDao.create(new Photo(0, event.id(), host.id(), null, 1,
                "seed-photos/reported.svg", takenAt, false));
        Report report = new Report(0, photo.id(), reporter.id(), "Revisar imagen",
                ReportStatus.PENDIENTE, takenAt.plusHours(1));

        assertTrue(reportDao.findById(999L).isEmpty());
        assertTrue(reportDao.findByStatus(ReportStatus.RESUELTO).isEmpty());
        assertThrows(DataAccessException.class, () -> reportDao.create(new Report(0, 999, reporter.id(),
                "Foto inexistente", ReportStatus.PENDIENTE, takenAt)));
        assertThrows(DataAccessException.class, () -> reportDao.create(new Report(0, photo.id(), 999,
                "Usuario inexistente", ReportStatus.PENDIENTE, takenAt)));

        Report savedReport = reportDao.create(report);
        assertTrue(savedReport.id() > 0);
        assertEquals(Optional.of(savedReport), reportDao.findById(savedReport.id()));
        assertEquals(1, reportDao.findByStatus(ReportStatus.PENDIENTE).size());
        assertEquals(1, reportDao.findAll().size());
        assertThrows(DuplicateKeyException.class, () -> reportDao.create(new Report(0, photo.id(), reporter.id(),
                "Reporte duplicado", ReportStatus.PENDIENTE, takenAt.plusHours(2))));

        Report resolvedReport = new Report(savedReport.id(), savedReport.photoId(), savedReport.userId(), savedReport.reason(),
                ReportStatus.RESUELTO, savedReport.createdAt());
        assertEquals(resolvedReport, reportDao.update(resolvedReport));
        assertEquals(Optional.of(resolvedReport), reportDao.findById(savedReport.id()));
        assertTrue(reportDao.findByStatus(ReportStatus.PENDIENTE).isEmpty());
        assertEquals(1, reportDao.findByStatus(ReportStatus.RESUELTO).size());
        assertThrows(EntityNotFoundException.class, () -> reportDao.update(new Report(999, photo.id(), reporter.id(),
                "Reporte inexistente", ReportStatus.PENDIENTE, takenAt)));

        assertTrue(reportDao.deleteById(savedReport.id()));
        assertTrue(reportDao.findById(savedReport.id()).isEmpty());
        assertTrue(reportDao.findByStatus(ReportStatus.RESUELTO).isEmpty());
        assertFalse(reportDao.deleteById(savedReport.id()));
    }

    @Test
    void allDaosParticipateInCallerRollbackWithoutClosingItsConnection() throws SQLException {
        connection.setAutoCommit(false);
        User user = userDao.create(createUser("rollback@example.test", "Rollback"));
        EventType type = eventTypeDao.create(new EventType(0, "Viaje"));
        Event event = eventDao.create(createEvent(type.id(), user.id(), "ROLL001"));
        Participant participant = participantDao.create(createParticipant(event.id(), user.id()));
        Challenge challenge = challengeDao.create(new Challenge(0, event.id(), "Reto transaccional"));
        LocalDateTime now = LocalDateTime.of(2026, 1, 2, 12, 0);
        Photo photo = photoDao.create(new Photo(0, event.id(), user.id(), challenge.id(), 1,
                "seed-photos/rollback.svg", now, false));
        Vote vote = voteDao.create(new Vote(event.id(), user.id(), photo.id(), now.plusMinutes(1)));
        Report report = reportDao.create(new Report(0, photo.id(), user.id(), "Revisar", ReportStatus.PENDIENTE,
                now.plusMinutes(2)));

        assertTrue(userDao.findById(user.id()).isPresent());
        assertTrue(eventTypeDao.findById(type.id()).isPresent());
        assertTrue(eventDao.findById(event.id()).isPresent());
        assertTrue(participantDao.findById(new ParticipantId(participant.eventId(), participant.userId())).isPresent());
        assertTrue(challengeDao.findById(challenge.id()).isPresent());
        assertTrue(photoDao.findById(photo.id()).isPresent());
        assertTrue(voteDao.findById(new VoteId(vote.eventId(), vote.userId())).isPresent());
        assertTrue(reportDao.findById(report.id()).isPresent());

        connection.rollback();

        assertTrue(userDao.findByEmail(user.email()).isEmpty());
        assertTrue(eventTypeDao.findAll().isEmpty());
        assertTrue(eventDao.findById(event.id()).isEmpty());
        assertTrue(participantDao.findById(new ParticipantId(participant.eventId(), participant.userId())).isEmpty());
        assertTrue(challengeDao.findById(challenge.id()).isEmpty());
        assertTrue(photoDao.findById(photo.id()).isEmpty());
        assertTrue(voteDao.findById(new VoteId(vote.eventId(), vote.userId())).isEmpty());
        assertTrue(reportDao.findById(report.id()).isEmpty());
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