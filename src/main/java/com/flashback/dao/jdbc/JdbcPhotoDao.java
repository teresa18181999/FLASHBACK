package com.flashback.dao.jdbc;

import com.flashback.dao.PhotoDao;
import com.flashback.exception.DataAccessException;
import com.flashback.exception.EntityNotFoundException;
import com.flashback.model.Photo;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class JdbcPhotoDao extends AbstractJdbcDao implements PhotoDao {

    public JdbcPhotoDao(Connection connection) {
        super(connection);
    }

    @Override
    public Optional<Photo> findById(Long id) {
        return queryOne("""
                        SELECT id, evento_id, usuario_id, reto_id, numero_disparo, ruta, fecha, retirada
                        FROM fotos
                        WHERE id = ?
                        """,
                statement -> statement.setLong(1, id), JdbcPhotoDao::mapPhoto);
    }

    @Override
    public List<Photo> findAll() {
        return query("""
                        SELECT id, evento_id, usuario_id, reto_id, numero_disparo, ruta, fecha, retirada
                        FROM fotos
                        ORDER BY id
                        """,
                statement -> { }, JdbcPhotoDao::mapPhoto);
    }

    @Override
    public List<Photo> findByEventId(long eventId) {
        return query("""
                        SELECT id, evento_id, usuario_id, reto_id, numero_disparo, ruta, fecha, retirada
                        FROM fotos
                        WHERE evento_id = ?
                        ORDER BY id
                        """,
                statement -> statement.setLong(1, eventId), JdbcPhotoDao::mapPhoto);
    }

    @Override
    public Photo create(Photo photo) {
        long id = insertAndReturnId("""
                        INSERT INTO fotos (evento_id, usuario_id, reto_id, numero_disparo, ruta, fecha, retirada)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """,
                statement -> {
                    statement.setLong(1, photo.eventId());
                    statement.setLong(2, photo.userId());
                    setNullableLong(statement, 3, photo.challengeId());
                    statement.setInt(4, photo.shotNumber());
                    statement.setString(5, photo.storagePath());
                    setDateTime(statement, 6, photo.takenAt());
                    statement.setBoolean(7, photo.withdrawn());
                });
        return findById(id).orElseThrow(() -> new DataAccessException("No se pudo recuperar la foto creada."));
    }

    @Override
    public Photo update(Photo photo) {
        executeUpdate("""
                        UPDATE fotos
                        SET evento_id = ?, usuario_id = ?, reto_id = ?, numero_disparo = ?, ruta = ?,
                            fecha = ?, retirada = ?
                        WHERE id = ?
                        """,
                statement -> {
                    statement.setLong(1, photo.eventId());
                    statement.setLong(2, photo.userId());
                    setNullableLong(statement, 3, photo.challengeId());
                    statement.setInt(4, photo.shotNumber());
                    statement.setString(5, photo.storagePath());
                    setDateTime(statement, 6, photo.takenAt());
                    statement.setBoolean(7, photo.withdrawn());
                    statement.setLong(8, photo.id());
                });
        return findById(photo.id()).orElseThrow(
                () -> new EntityNotFoundException("Foto no existe: " + photo.id() + "."));
    }

    @Override
    public boolean deleteById(Long id) {
        return executeUpdate("DELETE FROM fotos WHERE id = ?", statement -> statement.setLong(1, id)) > 0;
    }

    private static Photo mapPhoto(ResultSet resultSet) throws SQLException {
        return new Photo(
                resultSet.getLong("id"),
                resultSet.getLong("evento_id"),
                resultSet.getLong("usuario_id"),
                resultSet.getObject("reto_id", Long.class),
                resultSet.getInt("numero_disparo"),
                resultSet.getString("ruta"),
                readDateTime(resultSet, "fecha"),
                resultSet.getBoolean("retirada")
        );
    }
}