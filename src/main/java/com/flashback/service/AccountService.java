package com.flashback.service;

import com.flashback.dto.AccountStatsDto;
import com.flashback.dto.PhotoDto;
import com.flashback.model.Event;
import com.flashback.model.ParticipantStatus;
import com.flashback.model.Photo;
import com.flashback.model.Vote;
import com.flashback.storage.PhotoStorage;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;

public final class AccountService {
    private static final Logger LOGGER = Logger.getLogger(AccountService.class.getName());
    private final TransactionManager transactionManager;
    private final PhotoStorage photoStorage;
    private final Clock clock;

    public AccountService(TransactionManager transactionManager, PhotoStorage photoStorage, Clock clock) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
        this.photoStorage = Objects.requireNonNull(photoStorage, "photoStorage");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public AccountStatsDto statistics(long userId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireActiveUser(daos, userId);
            List<Event> events = daos.events().findAll();
            List<Long> participatedEventIds = daos.participants().findAll().stream()
                    .filter(participant -> participant.userId() == userId
                            && participant.status() == ParticipantStatus.ACTIVO)
                    .map(com.flashback.model.Participant::eventId).toList();
            long photosTaken = participatedEventIds.stream()
                    .mapToLong(eventId -> daos.photos().findByEventId(eventId).stream()
                            .filter(photo -> photo.userId() == userId).count()).sum();
            long votesReceived = participatedEventIds.stream()
                    .flatMap(eventId -> daos.votes().findByEventId(eventId).stream())
                    .filter(vote -> daos.photos().findById(vote.photoId())
                            .map(photo -> photo.userId() == userId && !photo.withdrawn()).orElse(false))
                    .count();
            long participatingEvents = participatedEventIds.size();
            long hostedEvents = events.stream().filter(event -> event.hostId() == userId).count();
            return new AccountStatsDto(hostedEvents, participatingEvents, photosTaken, votesReceived);
        });
    }

    public List<PhotoDto> winningPhotos(long userId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireActiveUser(daos, userId);
            LocalDateTime now = LocalDateTime.now(clock);
            List<PhotoDto> winners = new ArrayList<>();
            for (var participant : daos.participants().findAll()) {
                if (participant.userId() != userId || participant.status() != ParticipantStatus.ACTIVO) {
                    continue;
                }
                Event event = daos.events().findById(participant.eventId()).orElse(null);
                if (event == null || now.isBefore(event.revealsAt())) {
                    continue;
                }
                List<Photo> visiblePhotos = daos.photos().findByEventId(event.id()).stream()
                        .filter(photo -> !photo.withdrawn()).toList();
                Map<Long, Integer> counts = new HashMap<>();
                for (Vote vote : daos.votes().findByEventId(event.id())) {
                    counts.merge(vote.photoId(), 1, Integer::sum);
                }
                int maxVotes = visiblePhotos.stream().mapToInt(photo -> counts.getOrDefault(photo.id(), 0))
                        .max().orElse(0);
                if (maxVotes == 0) {
                    continue;
                }
                visiblePhotos.stream().filter(photo -> photo.userId() == userId
                                && counts.getOrDefault(photo.id(), 0) == maxVotes)
                        .map(ServiceSupport::toDto).forEach(winners::add);
            }
            return List.copyOf(winners);
        });
    }

    public void delete(long userId) {
        List<String> paths = transactionManager.execute(daos -> {
            ServiceSupport.requireActiveUser(daos, userId);
            List<String> storedPaths = new ArrayList<>();
            for (Event event : daos.events().findAll()) {
                for (Photo photo : daos.photos().findByEventId(event.id())) {
                    if (event.hostId() == userId || photo.userId() == userId) {
                        storedPaths.add(photo.storagePath());
                    }
                }
            }
            if (!daos.users().deleteById(userId)) {
                throw new ServiceException(404, "USER_NOT_FOUND", "El usuario no existe.");
            }
            return storedPaths;
        });
        for (String path : paths) {
            try {
                photoStorage.delete(path);
            } catch (IOException failure) {
                LOGGER.warning("No se pudo borrar un archivo privado tras eliminar la cuenta.");
            }
        }
    }
}
