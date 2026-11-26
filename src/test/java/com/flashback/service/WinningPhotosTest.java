package com.flashback.service;

import com.flashback.dao.*;
import com.flashback.model.*;
import com.flashback.storage.PhotoStorage;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WinningPhotosTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 1, 12, 0);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    private final UserDao users = mock(UserDao.class);
    private final EventDao events = mock(EventDao.class);
    private final ParticipantDao participants = mock(ParticipantDao.class);
    private final PhotoDao photos = mock(PhotoDao.class);
    private final VoteDao votes = mock(VoteDao.class);
    private final DaoContext daos = new DaoContext(users, mock(EventTypeDao.class), events, participants,
            mock(ChallengeDao.class), photos, votes, mock(ReportDao.class));
    private final TransactionManager transactions = new TransactionManager() {
        public <T> T execute(Function<DaoContext, T> operation) { return operation.apply(daos); }
    };
    private final AccountService service = new AccountService(transactions, mock(PhotoStorage.class), CLOCK);

    private void setup(LocalDateTime reveal) {
        when(users.findById(2L)).thenReturn(Optional.of(new User(2, "Member", "m@example.com", "hash", null,
                UserRole.USUARIO, false, true, true, NOW)));
        when(users.findById(3L)).thenReturn(Optional.of(new User(3, "Other", "o@example.com", "hash", null,
                UserRole.USUARIO, false, true, true, NOW)));
        when(participants.findAll()).thenReturn(List.of(new Participant(100, 2, ParticipantStatus.ACTIVO, 1, NOW)));
        when(events.findById(100L)).thenReturn(Optional.of(new Event(100, 1, 1, "Fiesta", NOW.minusDays(1), reveal, 10, "SECRET")));
    }

    private Photo photo(long id, long owner, boolean withdrawn) {
        return new Photo(id, 100, owner, null, 1, "private/secret.jpg", NOW.minusDays(1), withdrawn);
    }

    private Vote vote(long voter, long photoId) { return new Vote(100, voter, photoId, NOW); }

    @Test
    void winnersAreOrderedByRevealThenPhotoDateAndId() {
        setup(NOW.minusHours(2));
        when(participants.findAll()).thenReturn(List.of(new Participant(100, 2, ParticipantStatus.ACTIVO, 1, NOW),
                new Participant(101, 2, ParticipantStatus.ACTIVO, 1, NOW)));
        when(events.findById(101L)).thenReturn(Optional.of(new Event(101, 1, 1, "Recent", NOW.minusDays(1), NOW.minusHours(1), 10, "SECRET")));
        when(photos.findByEventId(100)).thenReturn(List.of(photo(1, 2, false)));
        when(votes.findByEventId(100)).thenReturn(List.of(vote(1, 1)));
        when(photos.findByEventId(101)).thenReturn(List.of(
                new Photo(2, 101, 2, null, 1, "a", NOW.minusHours(2), false),
                new Photo(4, 101, 2, null, 1, "b", NOW.minusHours(3), false),
                new Photo(3, 101, 2, null, 1, "c", NOW.minusHours(3), false)));
        when(votes.findByEventId(101)).thenReturn(List.of(new Vote(101, 1, 2, NOW),
                new Vote(101, 2, 4, NOW), new Vote(101, 3, 3, NOW)));

        assertEquals(List.of(3L, 4L, 2L, 1L), service.winningPhotos(2).stream().map(p -> p.photoId()).toList());
    }

    @Test
    void resultsAreOrderedByVotesThenPhotoDateAndId() {
        setup(NOW);
        when(participants.findById(new ParticipantId(100, 2)))
                .thenReturn(Optional.of(new Participant(100, 2, ParticipantStatus.ACTIVO, 1, NOW)));
        when(photos.findByEventId(100)).thenReturn(List.of(
                new Photo(1, 100, 2, null, 1, "a", NOW.minusHours(4), false),
                new Photo(2, 100, 2, null, 1, "b", NOW.minusHours(1), false),
                new Photo(4, 100, 2, null, 1, "c", NOW.minusHours(2), false),
                new Photo(3, 100, 2, null, 1, "d", NOW.minusHours(2), false)));
        when(votes.findByEventId(100)).thenReturn(List.of(vote(1, 2), vote(2, 4), vote(3, 3)));

        var result = new VoteService(transactions, CLOCK).results(2, 100);
        assertEquals(List.of(3L, 4L, 2L, 1L), result.photos().stream().map(p -> p.photo().id()).toList());
        assertEquals(List.of(3L, 4L, 2L), result.winningPhotoIds());
    }

    @Test
    void winnerIncludesSafePhotoAndEventDetails() {
        setup(NOW.minusHours(1));
        when(photos.findByEventId(100)).thenReturn(List.of(photo(10, 2, false), photo(11, 3, false)));
        when(votes.findByEventId(100)).thenReturn(List.of(vote(1, 10), vote(2, 10), vote(3, 11)));
        var result = service.winningPhotos(2);
        assertEquals(1, result.size());
        assertEquals(10, result.get(0).photoId());
        assertEquals(100, result.get(0).eventId());
        assertEquals(2, result.get(0).authorId());
        assertEquals("Member", result.get(0).authorName());
        assertTrue(result.get(0).mine());
        assertEquals(NOW.minusDays(1), result.get(0).takenAt());
        assertEquals("Fiesta", result.get(0).eventName());
        assertEquals(2, result.get(0).votes());
        assertFalse(result.get(0).toString().contains("secret"));
    }

    @Test
    void tiesReturnAllWinners() {
        setup(NOW);
        when(photos.findByEventId(100)).thenReturn(List.of(photo(10, 2, false), photo(11, 2, false), photo(12, 3, false)));
        when(votes.findByEventId(100)).thenReturn(List.of(vote(1, 10), vote(2, 11), vote(3, 12)));
        var result = service.winningPhotos(2);
        assertEquals(List.of(10L, 11L, 12L), result.stream().map(p -> p.photoId()).toList());
        assertFalse(result.get(2).mine());
        assertEquals("Other", result.get(2).authorName());
    }

    @Test
    void noVotesMeansNoWinners() {
        setup(NOW);
        when(photos.findByEventId(100)).thenReturn(List.of(photo(10, 2, false)));
        assertTrue(service.winningPhotos(2).isEmpty());
    }

    @Test
    void aMorePopularPhotoByAnotherUserIsReturned() {
        setup(NOW);
        when(photos.findByEventId(100)).thenReturn(List.of(photo(10, 2, false), photo(11, 3, false)));
        when(votes.findByEventId(100)).thenReturn(List.of(vote(1, 10), vote(2, 11), vote(3, 11)));
        var result = service.winningPhotos(2);
        assertEquals(List.of(11L), result.stream().map(p -> p.photoId()).toList());
        assertFalse(result.get(0).mine());
    }

    @Test
    void withdrawnPhotosAreExcludedFromCompetition() {
        setup(NOW);
        when(photos.findByEventId(100)).thenReturn(List.of(photo(10, 2, false), photo(11, 3, true), photo(12, 2, true)));
        when(votes.findByEventId(100)).thenReturn(List.of(vote(1, 10), vote(2, 11), vote(3, 11), vote(4, 12)));
        assertEquals(List.of(10L), service.winningPhotos(2).stream().map(p -> p.photoId()).toList());
    }

    @Test
    void hiddenAuthorNameIsVisibleOnlyToTheAuthor() {
        setup(NOW);
        when(users.findById(2L)).thenReturn(Optional.of(new User(2, "Member", "m@example.com", "hash", null,
                UserRole.USUARIO, false, false, true, NOW)));
        when(users.findById(3L)).thenReturn(Optional.of(new User(3, "Other", "o@example.com", "hash", null,
                UserRole.USUARIO, false, false, true, NOW)));
        when(photos.findByEventId(100)).thenReturn(List.of(photo(10, 2, false), photo(11, 3, false)));
        when(votes.findByEventId(100)).thenReturn(List.of(vote(1, 10), vote(2, 11)));
        var result = service.winningPhotos(2);
        assertTrue(result.get(0).mine());
        assertEquals("Member", result.get(0).authorName());
        assertFalse(result.get(1).mine());
        assertNull(result.get(1).authorName());
        assertEquals(3, result.get(1).authorId());
    }

    @Test
    void unrevealedEventsAreNotRead() {
        setup(NOW.plusNanos(1));
        assertTrue(service.winningPhotos(2).isEmpty());
        verify(photos, never()).findByEventId(100);
        verify(votes, never()).findByEventId(100);
    }

    @Test
    void expelledOrOtherParticipantsCannotExposePhotos() {
        setup(NOW);
        when(participants.findAll()).thenReturn(List.of(new Participant(100, 2, ParticipantStatus.EXPULSADO, 1, NOW),
                new Participant(100, 3, ParticipantStatus.ACTIVO, 1, NOW)));
        assertTrue(service.winningPhotos(2).isEmpty());
        verify(events, never()).findById(anyLong());
    }

    @Test
    void blockedOrMissingUsersAreRejected() {
        setup(NOW);
        when(users.findById(2L)).thenReturn(Optional.of(new User(2, "Member", "m@example.com", "hash", null,
                UserRole.USUARIO, true, true, true, NOW)), Optional.empty());
        assertEquals("USER_BLOCKED", assertThrows(ServiceException.class, () -> service.winningPhotos(2)).code());
        assertEquals("USER_NOT_FOUND", assertThrows(ServiceException.class, () -> service.winningPhotos(2)).code());
        verify(participants, never()).findAll();
    }
}