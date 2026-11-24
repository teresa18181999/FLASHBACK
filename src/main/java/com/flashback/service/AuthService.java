package com.flashback.service;

import com.flashback.dto.UserDto;
import com.flashback.exception.DuplicateKeyException;
import com.flashback.model.User;
import com.flashback.model.UserRole;
import org.mindrot.jbcrypt.BCrypt;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

public final class AuthService {
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private final TransactionManager transactionManager;
    private final Clock clock;

    public AuthService(TransactionManager transactionManager, Clock clock) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public UserDto register(String name, String email, String password) {
        String normalizedName = requireText(name, 80, "El nombre es obligatorio.");
        String normalizedEmail = normalizeEmail(email);
        validatePassword(password);
        String passwordHash = BCrypt.hashpw(password, BCrypt.gensalt(10));
        try {
            return transactionManager.execute(daos -> {
                User user = new User(0, normalizedName, normalizedEmail, passwordHash, null, UserRole.USUARIO,
                        false, true, true, LocalDateTime.now(clock));
                return ServiceSupport.toDto(daos.users().create(user));
            });
        } catch (DuplicateKeyException exception) {
            throw new ServiceException(409, "EMAIL_ALREADY_REGISTERED", "El correo ya está registrado.");
        }
    }

    public UserDto login(String email, String password) {
        String normalizedEmail = normalizeEmail(email);
        if (password == null || password.isEmpty()) {
            throw new ServiceException(401, "INVALID_CREDENTIALS", "Correo o contraseña incorrectos.");
        }
        return transactionManager.execute(daos -> {
            User user = daos.users().findByEmail(normalizedEmail)
                    .orElseThrow(() -> new ServiceException(401, "INVALID_CREDENTIALS",
                            "Correo o contraseña incorrectos."));
            if (user.blocked()) {
                throw new ServiceException(403, "USER_BLOCKED", "La cuenta está bloqueada.");
            }
            boolean passwordMatches;
            try {
                passwordMatches = BCrypt.checkpw(password, user.passwordHash());
            } catch (IllegalArgumentException invalidHash) {
                passwordMatches = false;
            }
            if (!passwordMatches) {
                throw new ServiceException(401, "INVALID_CREDENTIALS", "Correo o contraseña incorrectos.");
            }
            return ServiceSupport.toDto(user);
        });
    }

    public UserDto getCurrentUser(long userId) {
        return transactionManager.execute(daos -> ServiceSupport.toDto(ServiceSupport.requireActiveUser(daos, userId)));
    }

    public UserDto updateProfile(long userId, String name, String bio) {
        String normalizedName = requireText(name, 80, "El nombre es obligatorio.");
        if (bio != null && bio.length() > 2000) {
            throw new ServiceException(400, "INVALID_BIO", "La biografía supera el máximo permitido.");
        }
        return transactionManager.execute(daos -> {
            User user = ServiceSupport.requireActiveUser(daos, userId);
            User updated = new User(user.id(), normalizedName, user.email(), user.passwordHash(), bio,
                    user.role(), user.blocked(), user.showNameOnPhotos(), user.appNotifications(), user.createdAt());
            return ServiceSupport.toDto(daos.users().update(updated));
        });
    }

    public UserDto changePassword(long userId, String currentPassword, String newPassword) {
        validatePassword(newPassword);
        return transactionManager.execute(daos -> {
            User user = ServiceSupport.requireActiveUser(daos, userId);
            if (currentPassword == null || !BCrypt.checkpw(currentPassword, user.passwordHash())) {
                throw new ServiceException(401, "INVALID_CREDENTIALS", "La contraseña actual no es correcta.");
            }
            User updated = new User(user.id(), user.name(), user.email(), BCrypt.hashpw(newPassword, BCrypt.gensalt(10)),
                    user.bio(), user.role(), user.blocked(), user.showNameOnPhotos(), user.appNotifications(),
                    user.createdAt());
            return ServiceSupport.toDto(daos.users().update(updated));
        });
    }

    public UserDto updatePreferences(long userId, boolean showNameOnPhotos, boolean appNotifications) {
        return transactionManager.execute(daos -> {
            User user = ServiceSupport.requireActiveUser(daos, userId);
            User updated = new User(user.id(), user.name(), user.email(), user.passwordHash(), user.bio(), user.role(),
                    user.blocked(), showNameOnPhotos, appNotifications, user.createdAt());
            return ServiceSupport.toDto(daos.users().update(updated));
        });
    }

    private static String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new ServiceException(400, "INVALID_EMAIL", "El correo es obligatorio.");
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || !EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new ServiceException(400, "INVALID_EMAIL", "El correo no tiene un formato válido.");
        }
        return normalized;
    }

    private static String requireText(String value, int maxLength, String message) {
        if (value == null || value.isBlank() || value.trim().length() > maxLength) {
            throw new ServiceException(400, "INVALID_INPUT", message);
        }
        return value.trim();
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < 8
                || password.chars().noneMatch(Character::isUpperCase)
                || password.chars().noneMatch(Character::isDigit)) {
            throw new ServiceException(400, "WEAK_PASSWORD",
                    "La contraseña debe tener al menos ocho caracteres, una mayúscula y un número.");
        }
    }
}