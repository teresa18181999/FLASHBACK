package com.flashback.dao.jdbc;

import com.flashback.dao.UserDao;
import com.flashback.exception.DataAccessException;
import com.flashback.exception.EntityNotFoundException;
import com.flashback.model.User;
import com.flashback.model.UserRole;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class JdbcUserDao extends AbstractJdbcDao implements UserDao {

    public JdbcUserDao(Connection connection) {
        super(connection);
    }

    @Override
    public Optional<User> findById(Long id) {
        return queryOne("""
                        SELECT id, nombre, email, password_hash, bio, rol, bloqueado, mostrar_nombre_fotos,
                            avisos_app, fecha_alta, avatar_ruta
                        FROM usuarios
                        WHERE id = ?
                        """,
                statement -> statement.setLong(1, id), JdbcUserDao::mapUser);
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return queryOne("""
                        SELECT id, nombre, email, password_hash, bio, rol, bloqueado, mostrar_nombre_fotos,
                            avisos_app, fecha_alta, avatar_ruta
                        FROM usuarios
                        WHERE email = ?
                        """,
                statement -> statement.setString(1, email), JdbcUserDao::mapUser);
    }

    @Override
    public List<User> findAll() {
        return query("""
                        SELECT id, nombre, email, password_hash, bio, rol, bloqueado, mostrar_nombre_fotos,
                            avisos_app, fecha_alta, avatar_ruta
                        FROM usuarios
                        ORDER BY id
                        """,
                statement -> { }, JdbcUserDao::mapUser);
    }

    @Override
    public User create(User user) {
        long id = insertAndReturnId(
                """
                        INSERT INTO usuarios (nombre, email, password_hash, bio, rol, bloqueado,
                            mostrar_nombre_fotos, avisos_app)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                statement -> {
                    statement.setString(1, user.name());
                    statement.setString(2, user.email());
                    statement.setString(3, user.passwordHash());
                    statement.setString(4, user.bio());
                    statement.setString(5, user.role().name());
                    statement.setBoolean(6, user.blocked());
                    statement.setBoolean(7, user.showNameOnPhotos());
                    statement.setBoolean(8, user.appNotifications());
                }
        );
        return findById(id).orElseThrow(() -> new DataAccessException("No se pudo recuperar el usuario creado.", null));
    }

    @Override
    public User update(User user) {
        executeUpdate(
                """
                        UPDATE usuarios
                        SET nombre = ?, email = ?, password_hash = ?, bio = ?, rol = ?, bloqueado = ?,
                            mostrar_nombre_fotos = ?, avisos_app = ?
                        WHERE id = ?
                        """,
                statement -> {
                    statement.setString(1, user.name());
                    statement.setString(2, user.email());
                    statement.setString(3, user.passwordHash());
                    statement.setString(4, user.bio());
                    statement.setString(5, user.role().name());
                    statement.setBoolean(6, user.blocked());
                    statement.setBoolean(7, user.showNameOnPhotos());
                    statement.setBoolean(8, user.appNotifications());
                    statement.setLong(9, user.id());
                }
        );
        return findById(user.id()).orElseThrow(
                () -> new EntityNotFoundException("Usuario no existe: " + user.id() + "."));
    }

    @Override
    public boolean deleteById(Long id) {
        return executeUpdate("DELETE FROM usuarios WHERE id = ?", statement -> statement.setLong(1, id)) > 0;
    }

    @Override
    public Optional<User> findByIdForUpdate(long id) {
        return queryOne("""
                        SELECT id, nombre, email, password_hash, bio, rol, bloqueado, mostrar_nombre_fotos,
                            avisos_app, fecha_alta, avatar_ruta FROM usuarios WHERE id = ? FOR UPDATE
                        """, statement -> statement.setLong(1, id), JdbcUserDao::mapUser);
    }

    @Override
    public void updateAvatar(long id, String path) {
        if (executeUpdate("UPDATE usuarios SET avatar_ruta = ? WHERE id = ?", statement -> {
            statement.setString(1, path);
            statement.setLong(2, id);
        }) == 0) {
            throw new EntityNotFoundException("Usuario no existe: " + id + ".");
        }
    }

    private static User mapUser(ResultSet resultSet) throws SQLException {
        return new User(
                resultSet.getLong("id"),
                resultSet.getString("nombre"),
                resultSet.getString("email"),
                resultSet.getString("password_hash"),
                resultSet.getString("bio"),
                UserRole.valueOf(resultSet.getString("rol")),
                resultSet.getBoolean("bloqueado"),
                resultSet.getBoolean("mostrar_nombre_fotos"),
                resultSet.getBoolean("avisos_app"),
                readDateTime(resultSet, "fecha_alta"),
                resultSet.getString("avatar_ruta")
        );
    }
}