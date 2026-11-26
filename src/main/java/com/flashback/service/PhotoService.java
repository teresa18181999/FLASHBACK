package com.flashback.service;

import com.flashback.dto.PhotoContentDto;
import com.flashback.dto.PhotoDto;
import com.flashback.dto.ShotDto;
import com.flashback.dto.ShotReceiptDto;
import com.flashback.dto.ShotSummaryDto;
import com.flashback.dto.UserDto;
import com.flashback.exception.DuplicateKeyException;
import com.flashback.model.Challenge;
import com.flashback.model.Event;
import com.flashback.model.Participant;
import com.flashback.model.Photo;
import com.flashback.model.Report;
import com.flashback.model.ReportStatus;
import com.flashback.model.Vote;
import com.flashback.model.VoteId;
import com.flashback.storage.PhotoContent;
import com.flashback.storage.PhotoStorage;
import com.flashback.storage.StoredPhoto;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

public final class PhotoService {
    private static final Logger LOGGER = Logger.getLogger(PhotoService.class.getName());
    private final TransactionManager transactionManager;
    private final PhotoStorage photoStorage;
    private final Clock clock;

    public PhotoService(TransactionManager transactionManager, PhotoStorage photoStorage, Clock clock) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
        this.photoStorage = Objects.requireNonNull(photoStorage, "photoStorage");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public UserDto uploadAvatar(long userId, byte[] image) {
        AtomicReference<StoredPhoto> stored = new AtomicReference<>();
        AtomicReference<String> previous = new AtomicReference<>();
        UserDto result;
        try {
            result = transactionManager.execute(daos -> {
                var user = daos.users().findByIdForUpdate(userId)
                        .orElseThrow(() -> new ServiceException(404, "USER_NOT_FOUND", "El usuario no existe."));
                if (user.blocked()) {
                    throw new ServiceException(403, "USER_BLOCKED", "La cuenta está bloqueada.");
                }
                try {
                    stored.set(photoStorage.store(image));
                } catch (IOException failure) {
                    throw new ServiceException(500, "PHOTO_STORAGE_FAILED", "No se pudo guardar el avatar.");
                }
                previous.set(user.avatarPath());
                daos.users().updateAvatar(userId, stored.get().relativePath());
                return ServiceSupport.toDto(daos.users().findById(userId).orElseThrow());
            });
        } catch (RuntimeException | Error failure) {
            deleteCompensatingFile(stored.get());
            throw failure;
        }
        if (previous.get() != null) {
            deleteFile(previous.get());
        }
        return result;
    }

    public PhotoContentDto getAvatar(long userId, long targetId) {
        String path = transactionManager.execute(daos -> {
            ServiceSupport.requireActiveUser(daos, userId);
            var user = ServiceSupport.requireUser(daos, targetId);
            if (user.avatarPath() == null) {
                throw new ServiceException(404, "AVATAR_NOT_FOUND", "El avatar no existe.");
            }
            return user.avatarPath();
        });
        try {
            PhotoContent content = photoStorage.read(path);
            return new PhotoContentDto(content.contentType(), content.bytes());
        } catch (NoSuchFileException missing) {
            throw new ServiceException(404, "AVATAR_NOT_FOUND", "El avatar no existe.");
        } catch (IOException failure) {
            throw new ServiceException(500, "PHOTO_READ_FAILED", "No se pudo leer el avatar.");
        }
    }

    public ShotSummaryDto getShots(long userId, long eventId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireActiveParticipant(daos, eventId, userId);
            ServiceSupport.requireEvent(daos, eventId);
            Map<Long, List<Integer>> shotNumbers = new HashMap<>();
            daos.photos().findByEventId(eventId).stream()
                    .filter(photo -> !photo.withdrawn())
                    .forEach(photo -> shotNumbers.computeIfAbsent(photo.userId(), ignored -> new ArrayList<>())
                            .add(photo.shotNumber()));
            return new ShotSummaryDto(eventId, daos.participants().findByEventId(eventId).stream()
                    .map(participant -> {
                        List<Integer> numbers = shotNumbers.getOrDefault(participant.userId(), List.of()).stream()
                                .sorted().toList();
                        return new ShotDto(participant.userId(), participant.shotsTaken(), numbers);
                    }).toList());
        });
    }

    public ShotReceiptDto capture(long userId, long eventId, Long challengeId, byte[] image) {
        AtomicReference<StoredPhoto> storedPhoto = new AtomicReference<>();
        try {
            return transactionManager.execute(daos -> {
                Event event = ServiceSupport.requireEventForUpdate(daos, eventId);
                if (LocalDateTime.now(clock).isBefore(event.startsAt())) {
                    throw new ServiceException(409, "EVENT_NOT_STARTED", "El evento todavía no ha comenzado.");
                }
                if (!LocalDateTime.now(clock).isBefore(event.revealsAt())) {
                    throw new ServiceException(409, "EVENT_ALREADY_REVEALED", "El evento ya se ha revelado.");
                }
                Participant participant = ServiceSupport.requireActiveParticipantForUpdate(daos, eventId, userId);
                if (participant.shotsTaken() >= event.maxPhotos()) {
                    throw new ServiceException(409, "PHOTO_LIMIT_REACHED", "Ya has usado todas tus fotos");
                }
                if (challengeId != null) {
                    Challenge challenge = daos.challenges().findById(challengeId)
                            .orElseThrow(() -> new ServiceException(404, "CHALLENGE_NOT_FOUND", "El reto no existe."));
                    if (challenge.eventId() != eventId) {
                        throw new ServiceException(400, "CHALLENGE_EVENT_MISMATCH",
                                "El reto no pertenece a este evento.");
                    }
                }
                final StoredPhoto stored;
                try {
                    stored = photoStorage.store(image);
                    storedPhoto.set(stored);
                } catch (IOException failure) {
                    throw new ServiceException(500, "PHOTO_STORAGE_FAILED", "No se pudo guardar la fotografía.");
                }
                int shotNumber = participant.shotsTaken() + 1;
                daos.photos().create(new Photo(0, eventId, userId, challengeId, shotNumber, stored.relativePath(),
                        LocalDateTime.now(clock), false));
                daos.participants().update(new Participant(participant.eventId(), participant.userId(),
                        participant.status(), shotNumber, participant.joinedAt()));
                return new ShotReceiptDto(shotNumber, event.maxPhotos() - shotNumber);
            });
        } catch (RuntimeException | Error failure) {
            deleteCompensatingFile(storedPhoto.get());
            throw failure;
        }
    }

    public List<PhotoDto> listRevealed(long userId, long eventId) {
        return transactionManager.execute(daos -> {
            Event event = ServiceSupport.requireEvent(daos, eventId);
            ServiceSupport.requireActiveParticipant(daos, eventId, userId);
            ServiceSupport.requireRevealed(event, clock);
            return daos.photos().findByEventId(eventId).stream()
                    .filter(photo -> !photo.withdrawn())
                    .map(ServiceSupport::toDto).toList();
        });
    }

    public PhotoContentDto getContent(long userId, long photoId) {
        Photo photo = transactionManager.execute(daos -> {
            Photo found = daos.photos().findById(photoId)
                    .orElseThrow(() -> new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe."));
            Event event = ServiceSupport.requireEvent(daos, found.eventId());
            ServiceSupport.requireActiveParticipant(daos, found.eventId(), userId);
            ServiceSupport.requireRevealed(event, clock);
            if (found.withdrawn()) {
                throw new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe.");
            }
            return found;
        });
        try {
            PhotoContent content = photoStorage.read(photo.storagePath());
            return new PhotoContentDto(content.contentType(), content.bytes());
        } catch (IOException failure) {
            throw new ServiceException(500, "PHOTO_READ_FAILED", "No se pudo leer la fotografía.");
        }
    }

    public PhotoDto getMetadata(long userId, long photoId) {
        return transactionManager.execute(daos -> {
            Photo photo = daos.photos().findById(photoId)
                    .orElseThrow(() -> new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe."));
            Event event = ServiceSupport.requireEvent(daos, photo.eventId());
            ServiceSupport.requireActiveParticipant(daos, photo.eventId(), userId);
            ServiceSupport.requireRevealed(event, clock);
            if (photo.withdrawn()) {
                throw new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe.");
            }
            return ServiceSupport.toDto(photo);
        });
    }

    public void delete(long userId, long photoId) {
        String path = transactionManager.execute(daos -> {
            ServiceSupport.requireActiveUser(daos, userId);
            Photo photo = daos.photos().findById(photoId)
                    .orElseThrow(() -> new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe."));
            Event event = ServiceSupport.requireEvent(daos, photo.eventId());
            ServiceSupport.requireRevealed(event, clock);
            boolean owner = photo.userId() == userId;
            boolean host = event.hostId() == userId;
            if (!owner && !host) {
                throw new ServiceException(403, "PHOTO_DELETE_FORBIDDEN", "Solo el autor o el anfitrión pueden borrar la foto.");
            }
            removeVotesForPhoto(daos, photo);
            if (!daos.photos().deleteById(photoId)) {
                throw new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe.");
            }
            return photo.storagePath();
        });
        deleteFile(path);
    }

    public void report(long userId, long photoId, String reason) {
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new ServiceException(400, "INVALID_REPORT_REASON", "El motivo del reporte es obligatorio.");
        }
        try {
            transactionManager.execute(daos -> {
                Photo photo = daos.photos().findById(photoId)
                        .orElseThrow(() -> new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe."));
                Event event = ServiceSupport.requireEvent(daos, photo.eventId());
                ServiceSupport.requireActiveParticipant(daos, photo.eventId(), userId);
                ServiceSupport.requireRevealed(event, clock);
                if (photo.withdrawn()) {
                    throw new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe.");
                }
                daos.reports().create(new Report(0, photoId, userId, reason.trim(), ReportStatus.PENDIENTE,
                        LocalDateTime.now(clock)));
                return null;
            });
        } catch (DuplicateKeyException duplicateReport) {
            throw new ServiceException(409, "REPORT_ALREADY_EXISTS", "Ya has reportado esta foto.");
        }
    }

    static void removeVotesForPhoto(DaoContext daos, Photo photo) {
        for (Vote vote : daos.votes().findByEventId(photo.eventId())) {
            if (vote.photoId() == photo.id()) {
                daos.votes().deleteById(new VoteId(vote.eventId(), vote.userId()));
            }
        }
    }

    private void deleteCompensatingFile(StoredPhoto storedPhoto) {
        if (storedPhoto != null) {
            deleteFile(storedPhoto.relativePath());
        }
    }

    private void deleteFile(String path) {
        try {
            photoStorage.delete(path);
        } catch (IOException failure) {
            LOGGER.warning("No se pudo borrar un archivo privado tras una operación de fotografía.");
        }
    }
}