package com.flashback.service;

import com.flashback.dao.ChallengeDao;
import com.flashback.dao.EventDao;
import com.flashback.dao.EventTypeDao;
import com.flashback.dao.ParticipantDao;
import com.flashback.dao.PhotoDao;
import com.flashback.dao.ReportDao;
import com.flashback.dao.UserDao;
import com.flashback.dao.VoteDao;
import com.flashback.dto.CreateEventRequest;
import com.flashback.dto.ShotSummaryDto;
import com.flashback.dto.UpdateEventRequest;
import com.flashback.model.Event;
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
import com.flashback.storage.PhotoStorage;
import com.flashback.storage.PhotoContent;
import com.flashback.storage.StoredPhoto;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ServiceBusinessRulesTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 1, 12, 0);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void eventInProgressUsesUtcHalfOpenIntervalAtStartAndRevealBoundaries() {
        Event event = new Event(100, 1, 1, "Boundary", NOW, NOW.plusHours(1), 10, "BOUND01");

        assertFalse(ServiceSupport.isInProgress(event,
                Clock.fixed(NOW.minusNanos(1).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
        assertTrue(ServiceSupport.isInProgress(event,
                Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
        assertTrue(ServiceSupport.isInProgress(event,
                Clock.fixed(NOW.plusHours(1).minusNanos(1).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
        assertFalse(ServiceSupport.isInProgress(event,
                Clock.fixed(NOW.plusHours(1).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
        assertFalse(ServiceSupport.isInProgress(event,
                Clock.fixed(NOW.plusHours(1).plusNanos(1).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)));
    }

    @Test
    void captureRejectsThePhotoAfterTheParticipantReachedTheLimit() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.events.findByIdForUpdate(100L)).thenReturn(Optional.of(fixture.activeEvent));
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.participants.findByIdForUpdate(new ParticipantId(100, 2)))
                .thenReturn(Optional.of(fixture.participant(2, 2)));
        PhotoStorage storage = mock(PhotoStorage.class);

        ServiceException error = assertThrows(ServiceException.class,
                () -> new PhotoService(fixture.transactions, storage, CLOCK).capture(2, 100, null,
                        new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff}));

        assertEquals(409, error.httpStatus());
        assertEquals("PHOTO_LIMIT_REACHED", error.code());
        assertEquals("Ya has usado todas tus fotos", error.getMessage());
        verify(storage, never()).store(any());
        verify(fixture.photos, never()).create(any());
    }

    @Test
    void participantCannotReadTheirOwnPhotoBeforeReveal() throws Exception {
        Fixture fixture = new Fixture();
        Photo hiddenPhoto = new Photo(501, 100, 2, null, 1, "private/hidden.jpg", NOW.minusHours(1), false);
        when(fixture.photos.findById(501L)).thenReturn(Optional.of(hiddenPhoto));
        when(fixture.events.findById(100L)).thenReturn(Optional.of(fixture.activeEvent));
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.participants.findById(new ParticipantId(100, 2)))
                .thenReturn(Optional.of(fixture.participant(1, 2)));
        PhotoStorage storage = mock(PhotoStorage.class);

        ServiceException error = assertThrows(ServiceException.class,
                () -> new PhotoService(fixture.transactions, storage, CLOCK).getContent(2, 501));

        assertEquals(403, error.httpStatus());
        assertEquals("PHOTOS_NOT_REVEALED", error.code());
        verify(storage, never()).read(any());
    }

    @Test
    void administratorCannotReadOrRemoveReportedPhotoBeforeReveal() throws Exception {
        Fixture fixture = new Fixture();
        User admin = new User(3, "Admin", "admin@example.com", "unused", null, UserRole.ADMIN, false,
                true, true, NOW.minusDays(1));
        when(fixture.users.findById(3L)).thenReturn(Optional.of(admin));
        when(fixture.photos.findById(501L)).thenReturn(Optional.of(
                new Photo(501, 100, 2, null, 1, "private/hidden.jpg", NOW.minusHours(1), false)));
        when(fixture.events.findById(100L)).thenReturn(Optional.of(fixture.activeEvent));
        when(fixture.reports.findAll()).thenReturn(List.of(
                new Report(1, 501, 2, "reason", ReportStatus.PENDIENTE, NOW)));
        PhotoStorage storage = mock(PhotoStorage.class);
        AdminService service = new AdminService(fixture.transactions, storage, CLOCK);

        ServiceException readError = assertThrows(ServiceException.class, () -> service.reportedPhotoContent(3, 501));
        ServiceException removeError = assertThrows(ServiceException.class, () -> service.removeReportedPhoto(3, 501));

        assertEquals("PHOTOS_NOT_REVEALED", readError.code());
        assertEquals(403, readError.httpStatus());
        assertEquals("PHOTOS_NOT_REVEALED", removeError.code());
        assertEquals(403, removeError.httpStatus());
        verify(storage, never()).read(any());
        verify(storage, never()).delete(any());
        verify(fixture.photos, never()).update(any());
    }

    @Test
    void administratorCannotReadOrRemoveUnreportedRevealedPhoto() throws Exception {
        Fixture fixture = new Fixture();
        User admin = new User(3, "Admin", "admin@example.com", "unused", null, UserRole.ADMIN, false,
                true, true, NOW.minusDays(1));
        when(fixture.users.findById(3L)).thenReturn(Optional.of(admin));
        when(fixture.photos.findById(501L)).thenReturn(Optional.of(
                new Photo(501, 101, 2, null, 1, "private/revealed.jpg", NOW.minusDays(1), false)));
        when(fixture.events.findById(101L)).thenReturn(Optional.of(fixture.revealedEvent));
        PhotoStorage storage = mock(PhotoStorage.class);
        AdminService service = new AdminService(fixture.transactions, storage, CLOCK);

        assertEquals(404, assertThrows(ServiceException.class, () -> service.reportedPhotoContent(3, 501)).httpStatus());
        assertEquals(404, assertThrows(ServiceException.class, () -> service.removeReportedPhoto(3, 501)).httpStatus());
        verify(storage, never()).read(any());
        verify(storage, never()).delete(any());
        verify(fixture.photos, never()).update(any());
    }

    @Test
    void administratorCanModerateRevealedReportedPhotoAndResolvePendingReports() throws Exception {
        Fixture fixture = new Fixture();
        User admin = new User(3, "Admin", "admin@example.com", "unused", null, UserRole.ADMIN, false,
                true, true, NOW.minusDays(1));
        Photo photo = new Photo(501, 101, 2, null, 1, "private/revealed.jpg", NOW.minusDays(1), false);
        Report report = new Report(1, 501, 2, "reason", ReportStatus.PENDIENTE, NOW);
        when(fixture.users.findById(3L)).thenReturn(Optional.of(admin));
        when(fixture.photos.findById(501L)).thenReturn(Optional.of(photo));
        when(fixture.events.findById(101L)).thenReturn(Optional.of(fixture.revealedEvent));
        when(fixture.reports.findAll()).thenReturn(List.of(report));
        PhotoStorage storage = mock(PhotoStorage.class);
        when(storage.read("private/revealed.jpg")).thenReturn(new PhotoContent("image/jpeg", new byte[]{1}));
        AdminService service = new AdminService(fixture.transactions, storage, CLOCK);

        assertEquals("image/jpeg", service.reportedPhotoContent(3, 501).contentType());
        service.removeReportedPhoto(3, 501);

        verify(fixture.photos).update(new Photo(501, 101, 2, null, 1, "private/revealed.jpg",
                NOW.minusDays(1), true));
        verify(fixture.reports).update(new Report(1, 501, 2, "reason", ReportStatus.RESUELTO, NOW));
        verify(storage).delete("private/revealed.jpg");
    }

    @Test
    void preRevealShotSummaryContainsOnlyShotNumbersAndCounts() {
        Fixture fixture = new Fixture();
        Photo hiddenPhoto = new Photo(501, 100, 2, null, 1, "seed-photos/hidden.svg", NOW.minusHours(1), false);
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.participants.findById(new ParticipantId(100, 2)))
                .thenReturn(Optional.of(fixture.participant(2, 1)));
        when(fixture.events.findById(100L)).thenReturn(Optional.of(fixture.activeEvent));
        when(fixture.photos.findByEventId(100L)).thenReturn(List.of(hiddenPhoto));
        when(fixture.participants.findByEventId(100L)).thenReturn(List.of(fixture.participant(1, 2)));

        ShotSummaryDto result = new PhotoService(fixture.transactions, mock(PhotoStorage.class), CLOCK)
                .getShots(2, 100);

        assertEquals(1, result.participants().getFirst().shotsTaken());
        assertEquals(List.of(1), result.participants().getFirst().shotNumbers());
        assertFalse(result.toString().contains("seed-photos"));
        assertTrue(java.util.Arrays.stream(ShotSummaryDto.class.getRecordComponents())
                .noneMatch(component -> component.getName().toLowerCase().contains("path")));
    }

    @Test
    void authorCannotDeleteTheirPhotoBeforeReveal() {
        Fixture fixture = new Fixture();
        Photo photo = new Photo(501, 100, 2, null, 1, "private/photo.jpg", NOW.minusHours(1), false);
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.photos.findById(501L)).thenReturn(Optional.of(photo));
        when(fixture.events.findById(100L)).thenReturn(Optional.of(fixture.activeEvent));

        ServiceException error = assertThrows(ServiceException.class,
                () -> new PhotoService(fixture.transactions, mock(PhotoStorage.class), CLOCK).delete(2, 501));

        assertEquals(403, error.httpStatus());
        verify(fixture.photos, never()).deleteById(501L);
    }

    @Test
    void votingBeforeRevealIsForbidden() {
        Fixture fixture = new Fixture();
        when(fixture.events.findByIdForUpdate(100L)).thenReturn(Optional.of(fixture.activeEvent));

        ServiceException error = assertThrows(ServiceException.class,
                () -> new VoteService(fixture.transactions, CLOCK).cast(2, 100, 501));

        assertEquals(403, error.httpStatus());
        verify(fixture.votes, never()).create(any());
    }

    @Test
    void participantCanCastAtMostOneVotePerEvent() {
        Fixture fixture = new Fixture();
        Vote existing = new Vote(101, 2, 601, NOW.minusMinutes(2));
        Photo target = new Photo(602, 101, 1, null, 1, "seed-photos/photo.svg", NOW.minusHours(2), false);
        when(fixture.events.findByIdForUpdate(101L)).thenReturn(Optional.of(fixture.revealedEvent));
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.participants.findByIdForUpdate(new ParticipantId(101, 2)))
                .thenReturn(Optional.of(fixture.participantFor(101, 2, 0)));
        when(fixture.photos.findById(602L)).thenReturn(Optional.of(target));
        when(fixture.votes.findById(new VoteId(101, 2))).thenReturn(Optional.of(existing));

        ServiceException error = assertThrows(ServiceException.class,
                () -> new VoteService(fixture.transactions, CLOCK).cast(2, 101, 602));

        assertEquals(409, error.httpStatus());
        verify(fixture.votes, never()).create(any());
    }

    @Test
    void eventPhotoLimitRejectsZeroAndTwentyFive() {
        Fixture fixture = new Fixture();
        EventService service = new EventService(fixture.transactions, mock(PhotoStorage.class), CLOCK);
        CreateEventRequest zero = new CreateEventRequest(1, "Evento", NOW, NOW.plusDays(1), 0);
        CreateEventRequest twentyFive = new CreateEventRequest(1, "Evento", NOW, NOW.plusDays(1), 25);

        assertEquals(400, assertThrows(ServiceException.class, () -> service.create(1, zero)).httpStatus());
        assertEquals(400, assertThrows(ServiceException.class, () -> service.create(1, twentyFive)).httpStatus());
        verify(fixture.events, never()).create(any());
    }

    @Test
    void photoLimitCannotBeLoweredWhileEventIsInProgress() {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(1L)).thenReturn(Optional.of(fixture.host));
        when(fixture.events.findByIdForUpdate(100L)).thenReturn(Optional.of(fixture.activeEvent));
        UpdateEventRequest request = new UpdateEventRequest(null, null, null, null, 1);

        ServiceException error = assertThrows(ServiceException.class,
                () -> new EventService(fixture.transactions, mock(PhotoStorage.class), CLOCK).update(1, 100, request));

        assertEquals(409, error.httpStatus());
        assertEquals("PHOTO_LIMIT_CANNOT_DECREASE", error.code());
        verify(fixture.events, never()).update(any());
    }

    @Test
    void joiningWithUnknownInvitationCodeReturnsNotFound() {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.events.findByInvitationCode("MISSING")).thenReturn(Optional.empty());

        ServiceException error = assertThrows(ServiceException.class,
                () -> new EventService(fixture.transactions, mock(PhotoStorage.class), CLOCK).join(2, "MISSING"));

        assertEquals(404, error.httpStatus());
        assertEquals("INVITATION_NOT_FOUND", error.code());
    }

    @Test
    void expelledParticipantCannotRejoinUsingTheInvitationCode() {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.events.findByInvitationCode("ACTIVE1")).thenReturn(Optional.of(fixture.activeEvent));
        when(fixture.participants.findById(new ParticipantId(100, 2)))
                .thenReturn(Optional.of(new Participant(100, 2, ParticipantStatus.EXPULSADO, 1, NOW.minusDays(1))));

        ServiceException error = assertThrows(ServiceException.class,
                () -> new EventService(fixture.transactions, mock(PhotoStorage.class), CLOCK).join(2, "ACTIVE1"));

        assertEquals(403, error.httpStatus());
        assertEquals("PARTICIPANT_EXPELLED", error.code());
        verify(fixture.participants, never()).create(any());
    }

    @Test
    void blockedAccountCannotLogIn() {
        Fixture fixture = new Fixture();
        User blocked = new User(4, "Blocked", "blocked@example.com", "unused", null, UserRole.USUARIO, true,
                true, true, NOW.minusDays(1));
        when(fixture.users.findByEmail("blocked@example.com")).thenReturn(Optional.of(blocked));

        ServiceException error = assertThrows(ServiceException.class,
                () -> new AuthService(fixture.transactions, CLOCK).login("blocked@example.com", "AnyPass123"));

        assertEquals(403, error.httpStatus());
        assertEquals("USER_BLOCKED", error.code());
    }

    @Test
    void incorrectPasswordDoesNotAuthenticate() {
        Fixture fixture = new Fixture();
        when(fixture.users.findByEmail("member@example.com")).thenReturn(Optional.of(fixture.member));

        ServiceException error = assertThrows(ServiceException.class,
                () -> new AuthService(fixture.transactions, CLOCK).login("member@example.com", "WrongPass123"));

        assertEquals(401, error.httpStatus());
        assertEquals("INVALID_CREDENTIALS", error.code());
    }

    @Test
    void onlyHostCanExpelParticipants() {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.events.findByIdForUpdate(100L)).thenReturn(Optional.of(fixture.activeEvent));

        ServiceException error = assertThrows(ServiceException.class,
                () -> new EventService(fixture.transactions, mock(PhotoStorage.class), CLOCK).expel(2, 100, 3));

        assertEquals(403, error.httpStatus());
        verify(fixture.participants, never()).findByIdForUpdate(any());
    }

    @Test
    void successfulCaptureConsumesExactlyOneShotWithoutReturningAnImage() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.events.findByIdForUpdate(100L)).thenReturn(Optional.of(fixture.activeEvent));
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.participants.findByIdForUpdate(new ParticipantId(100, 2)))
                .thenReturn(Optional.of(fixture.participantFor(100, 2, 0)));
        when(fixture.photos.create(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(fixture.participants.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
        PhotoStorage storage = mock(PhotoStorage.class);
        when(storage.store(any())).thenReturn(new StoredPhoto("photos/generated.jpg", "image/jpeg"));

        var result = new PhotoService(fixture.transactions, storage, CLOCK).capture(2, 100, null,
                new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff});

        assertEquals(1, result.shotNumber());
        assertEquals(1, result.remainingPhotos());
        assertFalse(result.toString().contains("photos/generated.jpg"));
        verify(fixture.photos).create(any(Photo.class));
        verify(fixture.participants).update(any(Participant.class));
    }

    @Test
    void captureDeletesStoredFileWhenPhotoInsertionFails() throws Exception {
        Fixture fixture = new Fixture();
        when(fixture.events.findByIdForUpdate(100L)).thenReturn(Optional.of(fixture.activeEvent));
        when(fixture.users.findById(2L)).thenReturn(Optional.of(fixture.member));
        when(fixture.participants.findByIdForUpdate(new ParticipantId(100, 2)))
                .thenReturn(Optional.of(fixture.participantFor(100, 2, 0)));
        when(fixture.photos.create(any())).thenThrow(new IllegalStateException("database failure"));
        PhotoStorage storage = mock(PhotoStorage.class);
        when(storage.store(any())).thenReturn(new StoredPhoto("photos/generated.jpg", "image/jpeg"));

        assertThrows(IllegalStateException.class,
                () -> new PhotoService(fixture.transactions, storage, CLOCK).capture(2, 100, null,
                        new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff}));

        verify(storage).delete("photos/generated.jpg");
        verify(fixture.participants, never()).update(any());
    }

    @Test
    void eventMustNotCommitItsHostWithoutCreatingParticipant() {
        Fixture fixture = new Fixture();
        when(fixture.users.findById(1L)).thenReturn(Optional.of(fixture.host));
        when(fixture.eventTypes.findById(1L)).thenReturn(Optional.empty());

        ServiceException error = assertThrows(ServiceException.class,
                () -> new EventService(fixture.transactions, mock(PhotoStorage.class), CLOCK,
                        () -> "NEW0001").create(1, new CreateEventRequest(1, "Nuevo", NOW, NOW.plusDays(1), 10)));

        assertEquals(400, error.httpStatus());
        verify(fixture.events, never()).create(any());
        verify(fixture.participants, never()).create(any());
    }

    private static final class Fixture {
        private final UserDao users = mock(UserDao.class);
        private final EventTypeDao eventTypes = mock(EventTypeDao.class);
        private final EventDao events = mock(EventDao.class);
        private final ParticipantDao participants = mock(ParticipantDao.class);
        private final ChallengeDao challenges = mock(ChallengeDao.class);
        private final PhotoDao photos = mock(PhotoDao.class);
        private final VoteDao votes = mock(VoteDao.class);
        private final ReportDao reports = mock(ReportDao.class);
        private final DaoContext context = new DaoContext(users, eventTypes, events, participants, challenges,
                photos, votes, reports);
        private final TransactionManager transactions = new ImmediateTransactionManager(context);
        private final User host = new User(1, "Host", "host@example.com", "unused", null, UserRole.USUARIO, false,
                true, true, NOW.minusDays(2));
        private final User member = new User(2, "Member", "member@example.com",
                org.mindrot.jbcrypt.BCrypt.hashpw("CorrectPass123", org.mindrot.jbcrypt.BCrypt.gensalt()), null,
                UserRole.USUARIO, false, true, true, NOW.minusDays(2));
        private final Event activeEvent = new Event(100, 1, 1, "Active", NOW.minusHours(1), NOW.plusDays(1), 2,
                "ACTIVE1");
        private final Event revealedEvent = new Event(101, 1, 1, "Revealed", NOW.minusDays(2), NOW.minusHours(1), 10,
                "REVEAL1");

        private Participant participant(long shotsTaken, long userId) {
            return participantFor(100, userId, shotsTaken);
        }

        private Participant participantFor(long eventId, long userId, long shotsTaken) {
            return new Participant(eventId, userId, ParticipantStatus.ACTIVO, (int) shotsTaken, NOW.minusDays(1));
        }
    }

    private record ImmediateTransactionManager(DaoContext daos) implements TransactionManager {
        @Override
        public <T> T execute(Function<DaoContext, T> operation) {
            return operation.apply(daos);
        }
    }
}