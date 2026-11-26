package com.flashback.service;

import com.flashback.dto.ChallengeDto;
import com.flashback.dto.EventDto;
import com.flashback.dto.ParticipantDto;
import com.flashback.dto.PhotoDto;
import com.flashback.dto.ReportDto;
import com.flashback.dto.UserDto;
import com.flashback.dto.VoteDto;
import com.flashback.model.Challenge;
import com.flashback.model.Event;
import com.flashback.model.Participant;
import com.flashback.model.ParticipantId;
import com.flashback.model.ParticipantStatus;
import com.flashback.model.Photo;
import com.flashback.model.Report;
import com.flashback.model.User;
import com.flashback.model.Vote;
import com.flashback.model.UserRole;

import java.time.Clock;
import java.time.LocalDateTime;

final class ServiceSupport {
    private ServiceSupport() {
    }

    static User requireUser(DaoContext daos, long userId) {
        return daos.users().findById(userId)
                .orElseThrow(() -> new ServiceException(404, "USER_NOT_FOUND", "El usuario no existe."));
    }

    static User requireActiveUser(DaoContext daos, long userId) {
        User user = requireUser(daos, userId);
        if (user.blocked()) {
            throw new ServiceException(403, "USER_BLOCKED", "La cuenta está bloqueada.");
        }
        return user;
    }

    static Event requireEvent(DaoContext daos, long eventId) {
        return daos.events().findById(eventId)
                .orElseThrow(() -> new ServiceException(404, "EVENT_NOT_FOUND", "El evento no existe."));
    }

    static Event requireEventForUpdate(DaoContext daos, long eventId) {
        return daos.events().findByIdForUpdate(eventId)
                .orElseThrow(() -> new ServiceException(404, "EVENT_NOT_FOUND", "El evento no existe."));
    }

    static Participant requireActiveParticipant(DaoContext daos, long eventId, long userId) {
        requireActiveUser(daos, userId);
        Participant participant = daos.participants().findById(new ParticipantId(eventId, userId))
                .orElseThrow(() -> new ServiceException(403, "PARTICIPANT_REQUIRED", "No participas en este evento."));
        if (participant.status() != ParticipantStatus.ACTIVO) {
            throw new ServiceException(403, "PARTICIPANT_EXPELLED", "Tu participación en este evento está bloqueada.");
        }
        return participant;
    }

    static Participant requireActiveParticipantForUpdate(DaoContext daos, long eventId, long userId) {
        requireActiveUser(daos, userId);
        Participant participant = daos.participants().findByIdForUpdate(new ParticipantId(eventId, userId))
                .orElseThrow(() -> new ServiceException(403, "PARTICIPANT_REQUIRED", "No participas en este evento."));
        if (participant.status() != ParticipantStatus.ACTIVO) {
            throw new ServiceException(403, "PARTICIPANT_EXPELLED", "Tu participación en este evento está bloqueada.");
        }
        return participant;
    }

    static void requireHost(Event event, long userId) {
        if (event.hostId() != userId) {
            throw new ServiceException(403, "HOST_REQUIRED", "Solo el anfitrión puede realizar esta operación.");
        }
    }

    static void requireRevealed(Event event, Clock clock) {
        if (LocalDateTime.now(clock).isBefore(event.revealsAt())) {
            throw new ServiceException(403, "PHOTOS_NOT_REVEALED", "Las fotos aún no se han revelado.");
        }
    }

    static void requireNotRevealed(Event event, Clock clock) {
        if (!LocalDateTime.now(clock).isBefore(event.revealsAt())) {
            throw new ServiceException(409, "EVENT_ALREADY_REVEALED", "El evento ya se ha revelado.");
        }
    }

    static boolean isInProgress(Event event, Clock clock) {
        return isInProgress(event, LocalDateTime.now(clock));
    }

    private static boolean isInProgress(Event event, LocalDateTime now) {
        return !now.isBefore(event.startsAt()) && now.isBefore(event.revealsAt());
    }

    static EventDto toDto(Event event, Clock clock) {
        return toDto(event, LocalDateTime.now(clock));
    }

    static EventDto toDto(Event event, LocalDateTime now) {
        return new EventDto(event.id(), event.typeId(), event.hostId(), event.name(), event.startsAt(),
                event.revealsAt(), event.maxPhotos(), isInProgress(event, now), !now.isBefore(event.revealsAt()));
    }

    static UserDto toDto(User user) {
        return new UserDto(user.id(), user.name(), user.email(), user.bio(), user.role().name(), user.blocked(),
                user.showNameOnPhotos(), user.appNotifications(), user.createdAt(), user.avatarPath() != null);
    }

    static ParticipantDto toDto(Participant participant, String name) {
        return new ParticipantDto(participant.eventId(), participant.userId(), name, participant.status().name(),
                participant.shotsTaken(), participant.joinedAt());
    }

    static PhotoDto toDto(Photo photo) {
        return new PhotoDto(photo.id(), photo.eventId(), photo.userId(), photo.challengeId(), photo.shotNumber(),
                photo.takenAt(), photo.withdrawn());
    }

    static ChallengeDto toDto(Challenge challenge) {
        return new ChallengeDto(challenge.id(), challenge.eventId(), challenge.description());
    }

    static VoteDto toDto(Vote vote) {
        return new VoteDto(vote.eventId(), vote.userId(), vote.photoId(), vote.castAt());
    }

    static ReportDto toDto(Report report) {
        return new ReportDto(report.id(), report.photoId(), report.userId(), report.reason(), report.status().name(),
                report.createdAt());
    }

    static void requireAdmin(DaoContext daos, long userId) {
        User user = requireActiveUser(daos, userId);
        if (user.role() != UserRole.ADMIN) {
            throw new ServiceException(403, "ADMIN_REQUIRED", "Se requiere el rol ADMIN.");
        }
    }
}