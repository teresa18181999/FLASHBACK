package com.flashback.service;

import com.flashback.dto.AdminStatsDto;
import com.flashback.dto.AdminEventDto;
import com.flashback.dto.AdminReportDto;
import com.flashback.dto.EventDto;
import com.flashback.dto.PhotoContentDto;
import com.flashback.dto.ReportDto;
import com.flashback.dto.UserDto;
import com.flashback.model.Event;
import com.flashback.model.Photo;
import com.flashback.model.ParticipantStatus;
import com.flashback.model.Report;
import com.flashback.model.ReportStatus;
import com.flashback.model.User;
import com.flashback.model.Vote;
import com.flashback.storage.PhotoContent;
import com.flashback.storage.PhotoStorage;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;

public final class AdminService {
    private static final Logger LOGGER = Logger.getLogger(AdminService.class.getName());
    private final TransactionManager transactionManager;
    private final PhotoStorage photoStorage;
    private final Clock clock;

    public AdminService(TransactionManager transactionManager, PhotoStorage photoStorage, Clock clock) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
        this.photoStorage = Objects.requireNonNull(photoStorage, "photoStorage");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public AdminStatsDto statistics(long adminId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            List<Event> events = daos.events().findAll();
            long photoCount = events.stream().mapToLong(event -> daos.photos().findByEventId(event.id()).size()).sum();
            long pendingReports = daos.reports().findByStatus(ReportStatus.PENDIENTE).size();
            LocalDateTime now = LocalDateTime.now(clock);
            long activeEvents = events.stream().filter(event -> ServiceSupport.toDto(event, now).inProgress()).count();
            return new AdminStatsDto(daos.users().findAll().size(), events.size(), photoCount, pendingReports, activeEvents);
        });
    }

    public List<UserDto> users(long adminId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            return daos.users().findAll().stream().map(ServiceSupport::toDto).toList();
        });
    }

    public List<AdminEventDto> events(long adminId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            LocalDateTime now = LocalDateTime.now(clock);
            return daos.events().findAll().stream().map(event -> {
                EventDto dto = ServiceSupport.toDto(event, now);
                String typeName = daos.eventTypes().findById(event.typeId()).orElseThrow().name();
                String hostName = ServiceSupport.requireUser(daos, event.hostId()).name();
                long participantCount = daos.participants().findByEventId(event.id()).stream()
                        .filter(participant -> participant.status() == ParticipantStatus.ACTIVO).count();
                return new AdminEventDto(dto.id(), dto.typeId(), dto.hostId(), dto.name(), dto.startsAt(),
                        dto.revealsAt(), dto.maxPhotos(), dto.inProgress(), dto.revealed(), typeName, hostName,
                        participantCount);
            }).toList();
        });
    }

    public UserDto user(long adminId, long targetUserId) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            return ServiceSupport.toDto(ServiceSupport.requireUser(daos, targetUserId));
        });
    }

    public UserDto setBlocked(long adminId, long targetUserId, boolean blocked) {
        return transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            if (adminId == targetUserId && blocked) {
                throw new ServiceException(409, "CANNOT_BLOCK_SELF", "No puedes bloquear tu propia cuenta.");
            }
            User user = ServiceSupport.requireUser(daos, targetUserId);
            User updated = new User(user.id(), user.name(), user.email(), user.passwordHash(), user.bio(), user.role(),
                    blocked, user.showNameOnPhotos(), user.appNotifications(), user.createdAt());
            return ServiceSupport.toDto(daos.users().update(updated));
        });
    }

    public void deleteUser(long adminId, long targetUserId) {
        List<String> paths = transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            if (adminId == targetUserId) {
                throw new ServiceException(409, "CANNOT_DELETE_SELF", "No puedes eliminar tu propia cuenta.");
            }
            ServiceSupport.requireUser(daos, targetUserId);
            List<String> storedPaths = new ArrayList<>();
            for (Event event : daos.events().findAll()) {
                for (Photo photo : daos.photos().findByEventId(event.id())) {
                    if (event.hostId() == targetUserId || photo.userId() == targetUserId) {
                        storedPaths.add(photo.storagePath());
                    }
                }
            }
            if (!daos.users().deleteById(targetUserId)) {
                throw new ServiceException(404, "USER_NOT_FOUND", "El usuario no existe.");
            }
            return storedPaths;
        });
        deleteFiles(paths);
    }

    public List<AdminReportDto> reports(long adminId, String state) {
        ReportStatus status = state == null || state.isBlank() ? null : reportStatus(state);
        return transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            List<Report> reports = status == null ? daos.reports().findAll() : daos.reports().findByStatus(status);
            LocalDateTime now = LocalDateTime.now(clock);
            return reports.stream().map(report -> {
                Photo photo = daos.photos().findById(report.photoId()).orElseThrow();
                Event event = ServiceSupport.requireEvent(daos, photo.eventId());
                User author = ServiceSupport.requireUser(daos, photo.userId());
                User reporter = ServiceSupport.requireUser(daos, report.userId());
                return new AdminReportDto(report.id(), report.photoId(), report.userId(), report.reason(),
                        report.status().name(), report.createdAt(), author.id(), author.name(), event.name(),
                        !now.isBefore(event.revealsAt()), photo.withdrawn(), reporter.name());
            }).toList();
        });
    }

    public ReportDto updateReport(long adminId, long reportId, String state) {
        ReportStatus status = reportStatus(state);
        if (status != ReportStatus.IGNORADO && status != ReportStatus.RESUELTO) {
            throw new ServiceException(400, "INVALID_REPORT_STATUS", "El estado debe ser IGNORADO o RESUELTO.");
        }
        return transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            Report report = daos.reports().findById(reportId)
                    .orElseThrow(() -> new ServiceException(404, "REPORT_NOT_FOUND", "El reporte no existe."));
            return ServiceSupport.toDto(daos.reports().update(new Report(report.id(), report.photoId(),
                    report.userId(), report.reason(), status, report.createdAt())));
        });
    }

    public PhotoContentDto reportedPhotoContent(long adminId, long photoId) {
        Photo photo = transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            Photo found = daos.photos().findById(photoId)
                    .orElseThrow(() -> new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe."));
            Event event = ServiceSupport.requireEvent(daos, found.eventId());
            ServiceSupport.requireRevealed(event, clock);
            if (found.withdrawn() || daos.reports().findAll().stream().noneMatch(report -> report.photoId() == photoId)) {
                throw new ServiceException(404, "PHOTO_NOT_FOUND", "La foto reportada no existe.");
            }
            return found;
        });
        try {
            PhotoContent content = photoStorage.read(photo.storagePath());
            return new PhotoContentDto(content.contentType(), content.bytes());
        } catch (IOException failure) {
            throw new ServiceException(500, "PHOTO_READ_FAILED", "No se pudo leer la fotografía reportada.");
        }
    }

    public void removeReportedPhoto(long adminId, long photoId) {
        String path = transactionManager.execute(daos -> {
            ServiceSupport.requireAdmin(daos, adminId);
            Photo photo = daos.photos().findById(photoId)
                    .orElseThrow(() -> new ServiceException(404, "PHOTO_NOT_FOUND", "La foto no existe."));
            Event event = ServiceSupport.requireEvent(daos, photo.eventId());
            ServiceSupport.requireRevealed(event, clock);
            List<Report> photoReports = daos.reports().findAll().stream()
                    .filter(report -> report.photoId() == photoId).toList();
            if (photoReports.isEmpty()) {
                throw new ServiceException(404, "REPORT_NOT_FOUND", "La foto no tiene reportes.");
            }
            if (photo.withdrawn()) {
                throw new ServiceException(409, "PHOTO_ALREADY_WITHDRAWN", "La foto ya fue retirada.");
            }
            Photo withdrawn = new Photo(photo.id(), photo.eventId(), photo.userId(), photo.challengeId(),
                    photo.shotNumber(), photo.storagePath(), photo.takenAt(), true);
            daos.photos().update(withdrawn);
            for (Vote vote : daos.votes().findByEventId(photo.eventId())) {
                if (vote.photoId() == photoId) {
                    daos.votes().deleteById(new com.flashback.model.VoteId(vote.eventId(), vote.userId()));
                }
            }
            for (Report report : photoReports) {
                if (report.status() == ReportStatus.PENDIENTE) {
                    daos.reports().update(new Report(report.id(), report.photoId(), report.userId(), report.reason(),
                            ReportStatus.RESUELTO, report.createdAt()));
                }
            }
            return photo.storagePath();
        });
        deleteFile(path);
    }

    private static ReportStatus reportStatus(String state) {
        try {
            return ReportStatus.valueOf(state);
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new ServiceException(400, "INVALID_INPUT", "El valor del estado no es válido.");
        }
    }

    private void deleteFiles(List<String> paths) {
        paths.forEach(this::deleteFile);
    }

    private void deleteFile(String path) {
        try {
            photoStorage.delete(path);
        } catch (IOException failure) {
            LOGGER.warning("No se pudo borrar un archivo privado tras confirmar el cambio en BD.");
        }
    }
}