package com.flashback.service;

import com.flashback.dto.ChallengeDto;
import com.flashback.model.Challenge;
import com.flashback.model.Event;
import com.flashback.model.Photo;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

public final class ChallengeService {
    private final TransactionManager transactionManager;
    private final Clock clock;

    public ChallengeService(TransactionManager transactionManager, Clock clock) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public List<ChallengeDto> list(long userId, long eventId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireActiveParticipant(daos, eventId, userId);
            return daos.challenges().findByEventId(eventId).stream().map(ServiceSupport::toDto).toList();
        });
    }

    public ChallengeDto create(long hostId, long eventId, String description) {
        String normalized = validateDescription(description);
        return transactionManager.execute(daos -> {
            Event event = ServiceSupport.requireEventForUpdate(daos, eventId);
            ServiceSupport.requireActiveUser(daos, hostId);
            ServiceSupport.requireHost(event, hostId);
            ServiceSupport.requireNotRevealed(event, clock);
            return ServiceSupport.toDto(daos.challenges().create(new Challenge(0, eventId, normalized)));
        });
    }

    public ChallengeDto update(long hostId, long eventId, long challengeId, String description) {
        String normalized = validateDescription(description);
        return transactionManager.execute(daos -> {
            Event event = ServiceSupport.requireEventForUpdate(daos, eventId);
            ServiceSupport.requireActiveUser(daos, hostId);
            ServiceSupport.requireHost(event, hostId);
            ServiceSupport.requireNotRevealed(event, clock);
            Challenge challenge = daos.challenges().findById(challengeId)
                    .filter(candidate -> candidate.eventId() == eventId)
                    .orElseThrow(() -> new ServiceException(404, "CHALLENGE_NOT_FOUND", "El reto no existe."));
            return ServiceSupport.toDto(daos.challenges().update(
                    new Challenge(challenge.id(), challenge.eventId(), normalized)));
        });
    }

    public void delete(long hostId, long eventId, long challengeId) {
        transactionManager.execute(daos -> {
            Event event = ServiceSupport.requireEventForUpdate(daos, eventId);
            ServiceSupport.requireActiveUser(daos, hostId);
            ServiceSupport.requireHost(event, hostId);
            ServiceSupport.requireNotRevealed(event, clock);
            Challenge challenge = daos.challenges().findById(challengeId)
                    .filter(candidate -> candidate.eventId() == eventId)
                    .orElseThrow(() -> new ServiceException(404, "CHALLENGE_NOT_FOUND", "El reto no existe."));
            boolean used = daos.photos().findByEventId(eventId).stream()
                    .map(Photo::challengeId).anyMatch(id -> id != null && id == challenge.id());
            if (used) {
                throw new ServiceException(409, "CHALLENGE_IN_USE", "No se puede borrar un reto asociado a una foto.");
            }
            daos.challenges().deleteById(challengeId);
            return null;
        });
    }

    private static String validateDescription(String description) {
        if (description == null || description.isBlank() || description.trim().length() > 240) {
            throw new ServiceException(400, "INVALID_CHALLENGE", "La descripción del reto es obligatoria.");
        }
        return description.trim();
    }
}