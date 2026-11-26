package com.flashback.service;

import com.flashback.dto.EventResultsDto;
import com.flashback.dto.PhotoResultDto;
import com.flashback.dto.VoteDto;
import com.flashback.exception.DuplicateKeyException;
import com.flashback.model.Challenge;
import com.flashback.model.Event;
import com.flashback.model.Photo;
import com.flashback.model.Vote;
import com.flashback.model.VoteId;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class VoteService {
    private final TransactionManager transactionManager;
    private final Clock clock;

    public VoteService(TransactionManager transactionManager, Clock clock) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public VoteDto cast(long userId, long eventId, long photoId) {
        try {
            return transactionManager.execute(daos -> {
                Event event = ServiceSupport.requireEventForUpdate(daos, eventId);
                ServiceSupport.requireRevealed(event, clock);
                ServiceSupport.requireActiveParticipantForUpdate(daos, eventId, userId);
                Photo photo = daos.photos().findById(photoId)
                        .orElseThrow(() -> new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe."));
                if (photo.eventId() != eventId || photo.withdrawn()) {
                    throw new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe en este evento.");
                }
                VoteId voteId = new VoteId(eventId, userId);
                if (daos.votes().findById(voteId).isPresent()) {
                    throw new ServiceException(409, "VOTE_ALREADY_CAST", "Ya has votado en este evento.");
                }
                Vote vote = daos.votes().create(new Vote(eventId, userId, photoId, LocalDateTime.now(clock)));
                return ServiceSupport.toDto(vote);
            });
        } catch (DuplicateKeyException duplicateVote) {
            throw new ServiceException(409, "VOTE_ALREADY_CAST", "Ya has votado en este evento.");
        }
    }

    public EventResultsDto results(long userId, long eventId) {
        return transactionManager.execute(daos -> {
            Event event = ServiceSupport.requireEvent(daos, eventId);
            ServiceSupport.requireActiveParticipant(daos, eventId, userId);
            ServiceSupport.requireRevealed(event, clock);
            List<Photo> visiblePhotos = daos.photos().findByEventId(eventId).stream()
                    .filter(photo -> !photo.withdrawn()).toList();
            Map<Long, Integer> voteCounts = new HashMap<>();
            daos.votes().findByEventId(eventId).forEach(vote ->
                    voteCounts.merge(vote.photoId(), 1, Integer::sum));
            List<PhotoResultDto> results = visiblePhotos.stream()
                    .map(photo -> new PhotoResultDto(ServiceSupport.toDto(photo), voteCounts.getOrDefault(photo.id(), 0)))
                    .sorted(Comparator.comparingInt(PhotoResultDto::votes).reversed()
                            .thenComparing(result -> result.photo().takenAt())
                            .thenComparingLong(result -> result.photo().id())).toList();
            int maxVotes = results.stream().mapToInt(PhotoResultDto::votes).max().orElse(0);
            List<Long> winners = maxVotes == 0 ? List.of() : results.stream()
                    .filter(result -> result.votes() == maxVotes)
                    .map(result -> result.photo().id()).toList();
            Set<Long> completedChallenges = new HashSet<>();
            visiblePhotos.stream().map(Photo::challengeId).filter(Objects::nonNull).forEach(completedChallenges::add);
            List<Long> completed = daos.challenges().findByEventId(eventId).stream()
                    .map(Challenge::id).filter(completedChallenges::contains).sorted().toList();
            return new EventResultsDto(eventId, results, winners, completed);
        });
    }
}