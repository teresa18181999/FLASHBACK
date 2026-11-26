package com.flashback.service;

import com.flashback.dto.CreateEventRequest;
import com.flashback.dto.EventDto;
import com.flashback.dto.ParticipantDto;
import com.flashback.dto.UpdateEventRequest;
import com.flashback.exception.DuplicateKeyException;
import com.flashback.model.Event;
import com.flashback.model.Participant;
import com.flashback.model.ParticipantId;
import com.flashback.model.ParticipantStatus;
import com.flashback.model.Photo;
import com.flashback.model.Vote;
import com.flashback.storage.PhotoStorage;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.regex.Pattern;

public final class EventService {
    private static final Logger LOGGER = Logger.getLogger(EventService.class.getName());
    private static final Pattern INVITATION_CODE = Pattern.compile("[A-Z0-9]{7}");
    private static final char[] CODE_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();
    private final TransactionManager transactionManager;
    private final PhotoStorage photoStorage;
    private final Clock clock;
    private final Supplier<String> invitationCodeGenerator;

    public EventService(TransactionManager transactionManager, PhotoStorage photoStorage, Clock clock) {
        this(transactionManager, photoStorage, clock, EventService::generateInvitationCode);
    }

    EventService(TransactionManager transactionManager, PhotoStorage photoStorage, Clock clock,
                 Supplier<String> invitationCodeGenerator) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
        this.photoStorage = Objects.requireNonNull(photoStorage, "photoStorage");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.invitationCodeGenerator = Objects.requireNonNull(invitationCodeGenerator, "invitationCodeGenerator");
    }

    public EventDto create(long hostId, CreateEventRequest request) {
        Objects.requireNonNull(request, "request");
        String name = requiredText(request.name(), 120, "El nombre del evento es obligatorio.");
        validateMaxPhotos(request.maxPhotos());
        validateDates(request.startsAt(), request.revealsAt());
        if (request.typeId() <= 0) {
            throw invalid("INVALID_EVENT_TYPE", "Debes seleccionar un tipo de evento válido.");
        }

        for (int attempt = 0; attempt < 5; attempt++) {
            String code = invitationCodeGenerator.get();
            if (code == null || !INVITATION_CODE.matcher(code).matches()) {
                throw new IllegalStateException("El generador produjo un código de invitación no válido.");
            }
            try {
                return transactionManager.execute(daos -> {
                    ServiceSupport.requireActiveUser(daos, hostId);
                    if (daos.eventTypes().findById(request.typeId()).isEmpty()) {
                        throw new ServiceException(400, "INVALID_EVENT_TYPE", "El tipo de evento no existe.");
                    }
                    Event saved = daos.events().create(new Event(0, request.typeId(), hostId, name,
                            request.startsAt(), request.revealsAt(), request.maxPhotos(), code));
                    daos.participants().create(new Participant(saved.id(), hostId, ParticipantStatus.ACTIVO, 0,
                            LocalDateTime.now(clock)));
                    return ServiceSupport.toDto(saved, clock);
                });
            } catch (DuplicateKeyException duplicateCode) {
                if (attempt == 4) {
                    throw new ServiceException(409, "INVITATION_CODE_UNAVAILABLE",
                            "No se pudo generar un código de invitación único.");
                }
            }
        }
        throw new ServiceException(409, "INVITATION_CODE_UNAVAILABLE", "No se pudo generar un código único.");
    }

    public List<EventDto> listMine(long userId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireActiveUser(daos, userId);
            LocalDateTime now = LocalDateTime.now(clock);
            List<EventDto> events = new ArrayList<>();
            daos.participants().findAll().stream()
                    .filter(participant -> participant.userId() == userId
                            && participant.status() == ParticipantStatus.ACTIVO)
                    .map(Participant::eventId)
                    .map(daos.events()::findById)
                    .flatMap(java.util.Optional::stream)
                    .map(event -> ServiceSupport.toDto(event, now))
                    .forEach(events::add);
            return List.copyOf(events);
        });
    }

    public EventDto get(long userId, long eventId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireActiveParticipant(daos, eventId, userId);
            return ServiceSupport.toDto(ServiceSupport.requireEvent(daos, eventId), clock);
        });
    }

    public String invitationCode(long hostId, long eventId) {
        return transactionManager.execute(daos -> {
            Event event = ServiceSupport.requireEvent(daos, eventId);
            ServiceSupport.requireActiveUser(daos, hostId);
            ServiceSupport.requireHost(event, hostId);
            return event.invitationCode();
        });
    }

    public EventDto join(long userId, String invitationCode) {
        if (invitationCode == null || !INVITATION_CODE.matcher(invitationCode).matches()) {
            throw new ServiceException(404, "INVITATION_NOT_FOUND", "El código de invitación no existe.");
        }
        try {
            return transactionManager.execute(daos -> {
                ServiceSupport.requireActiveUser(daos, userId);
                Event event = daos.events().findByInvitationCode(invitationCode)
                        .orElseThrow(() -> new ServiceException(404, "INVITATION_NOT_FOUND",
                                "El código de invitación no existe."));
                ServiceSupport.requireNotRevealed(event, clock);
                ParticipantId participantId = new ParticipantId(event.id(), userId);
                var existing = daos.participants().findById(participantId);
                if (existing.isPresent()) {
                    if (existing.get().status() == ParticipantStatus.EXPULSADO) {
                        throw new ServiceException(403, "PARTICIPANT_EXPELLED",
                                "No puedes volver a unirte a este evento.");
                    }
                    throw new ServiceException(409, "ALREADY_PARTICIPATING", "Ya participas en este evento.");
                }
                daos.participants().create(new Participant(event.id(), userId, ParticipantStatus.ACTIVO, 0,
                        LocalDateTime.now(clock)));
                return ServiceSupport.toDto(event, clock);
            });
        } catch (DuplicateKeyException duplicateJoin) {
            throw new ServiceException(409, "ALREADY_PARTICIPATING", "Ya participas en este evento.");
        }
    }

    public EventDto update(long hostId, long eventId, UpdateEventRequest request) {
        Objects.requireNonNull(request, "request");
        return transactionManager.execute(daos -> {
            ServiceSupport.requireActiveUser(daos, hostId);
            Event event = ServiceSupport.requireEventForUpdate(daos, eventId);
            ServiceSupport.requireHost(event, hostId);
            if (!LocalDateTime.now(clock).isBefore(event.revealsAt())) {
                throw new ServiceException(409, "EVENT_ALREADY_REVEALED", "No se puede editar un evento revelado.");
            }
            long typeId = request.typeId() == null ? event.typeId() : request.typeId();
            String name = request.name() == null ? event.name()
                    : requiredText(request.name(), 120, "El nombre del evento es obligatorio.");
            LocalDateTime startsAt = request.startsAt() == null ? event.startsAt() : request.startsAt();
            LocalDateTime revealsAt = request.revealsAt() == null ? event.revealsAt() : request.revealsAt();
            int maxPhotos = request.maxPhotos() == null ? event.maxPhotos() : request.maxPhotos();
            if (typeId <= 0 || request.typeId() != null && daos.eventTypes().findById(typeId).isEmpty()) {
                throw new ServiceException(400, "INVALID_EVENT_TYPE", "El tipo de evento no existe.");
            }
            validateMaxPhotos(maxPhotos);
            validateDates(startsAt, revealsAt);
            if (ServiceSupport.isInProgress(event, clock) && maxPhotos < event.maxPhotos()) {
                throw new ServiceException(409, "PHOTO_LIMIT_CANNOT_DECREASE",
                        "Con el evento en curso, el límite de fotos solo puede aumentar.");
            }
            Event updated = new Event(event.id(), typeId, event.hostId(), name, startsAt, revealsAt, maxPhotos,
                    event.invitationCode());
            return ServiceSupport.toDto(daos.events().update(updated), clock);
        });
    }

    public void delete(long hostId, long eventId) {
        List<String> paths = transactionManager.execute(daos -> {
            ServiceSupport.requireActiveUser(daos, hostId);
            Event event = ServiceSupport.requireEventForUpdate(daos, eventId);
            ServiceSupport.requireHost(event, hostId);
            List<String> photoPaths = daos.photos().findByEventId(eventId).stream()
                    .map(Photo::storagePath).toList();
            if (!daos.events().deleteById(eventId)) {
                throw new ServiceException(404, "EVENT_NOT_FOUND", "El evento no existe.");
            }
            return photoPaths;
        });
        deleteFiles(paths);
    }

    public List<ParticipantDto> participants(long userId, long eventId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireActiveParticipant(daos, eventId, userId);
            return daos.participants().findByEventId(eventId).stream()
                    .map(participant -> ServiceSupport.toDto(participant,
                            ServiceSupport.requireUser(daos, participant.userId()).name()))
                    .toList();
        });
    }

    public void expel(long hostId, long eventId, long participantUserId) {
        List<String> photoPaths = transactionManager.execute(daos -> {
            ServiceSupport.requireActiveUser(daos, hostId);
            Event event = ServiceSupport.requireEventForUpdate(daos, eventId);
            ServiceSupport.requireHost(event, hostId);
            if (participantUserId == hostId) {
                throw new ServiceException(409, "HOST_CANNOT_BE_EXPELLED", "El anfitrión no puede expulsarse.");
            }
            ParticipantId participantId = new ParticipantId(eventId, participantUserId);
            Participant participant = daos.participants().findByIdForUpdate(participantId)
                    .orElseThrow(() -> new ServiceException(404, "PARTICIPANT_NOT_FOUND",
                            "El participante no existe en este evento."));
            if (participant.status() == ParticipantStatus.EXPULSADO) {
                throw new ServiceException(409, "PARTICIPANT_ALREADY_EXPELLED", "El participante ya fue expulsado.");
            }
            List<Photo> removedPhotos = daos.photos().findByEventId(eventId).stream()
                    .filter(photo -> photo.userId() == participantUserId).toList();
            List<Long> removedPhotoIds = removedPhotos.stream().map(Photo::id).toList();
            for (Vote vote : daos.votes().findByEventId(eventId)) {
                if (vote.userId() == participantUserId || removedPhotoIds.contains(vote.photoId())) {
                    daos.votes().deleteById(new com.flashback.model.VoteId(eventId, vote.userId()));
                }
            }
            removedPhotos.forEach(photo -> daos.photos().deleteById(photo.id()));
            daos.participants().update(new Participant(participant.eventId(), participant.userId(),
                    ParticipantStatus.EXPULSADO, participant.shotsTaken(), participant.joinedAt()));
            return removedPhotos.stream().map(Photo::storagePath).toList();
        });
        deleteFiles(photoPaths);
    }

    static void validateMaxPhotos(int maxPhotos) {
        if (maxPhotos < 1 || maxPhotos > 24) {
            throw invalid("INVALID_MAX_PHOTOS", "El límite debe estar entre 1 y 24 fotos.");
        }
    }

    private static void validateDates(LocalDateTime startsAt, LocalDateTime revealsAt) {
        if (startsAt == null || revealsAt == null || revealsAt.isBefore(startsAt)) {
            throw invalid("INVALID_EVENT_DATES", "La hora de revelado debe ser igual o posterior al inicio.");
        }
    }

    private static String requiredText(String value, int maxLength, String message) {
        if (value == null || value.isBlank() || value.trim().length() > maxLength) {
            throw invalid("INVALID_EVENT", message);
        }
        return value.trim();
    }

    private static ServiceException invalid(String code, String message) {
        return new ServiceException(400, code, message);
    }

    private void deleteFiles(List<String> paths) {
        for (String path : paths) {
            try {
                photoStorage.delete(path);
            } catch (IOException failure) {
                LOGGER.warning("No se pudo borrar un archivo privado tras confirmar el borrado en BD.");
            }
        }
    }

    private static String generateInvitationCode() {
        char[] code = new char[7];
        for (int index = 0; index < code.length; index++) {
            code[index] = CODE_ALPHABET[RANDOM.nextInt(CODE_ALPHABET.length)];
        }
        return new String(code);
    }
}