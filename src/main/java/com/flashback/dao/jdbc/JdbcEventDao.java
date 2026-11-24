package com.flashback.dao.jdbc;

import com.flashback.dao.EventDao;
import com.flashback.exception.DataAccessException;
import com.flashback.exception.EntityNotFoundException;
import com.flashback.model.Event;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class JdbcEventDao extends AbstractJdbcDao implements EventDao {

    public JdbcEventDao(Connection connection) {
        super(connection);
    }

    @Override
    public Optional<Event> findById(Long id) {
        return queryOne("""
                        SELECT id, tipo_id, anfitrion_id, nombre, fecha_inicio, hora_revelado,
                            max_fotos, codigo_invitacion
                        FROM eventos
                        WHERE id = ?
                        """,
                statement -> statement.setLong(1, id), JdbcEventDao::mapEvent);
    }

    @Override
    public Optional<Event> findByIdForUpdate(long id) {
        return queryOne("""
                        SELECT id, tipo_id, anfitrion_id, nombre, fecha_inicio, hora_revelado,
                            max_fotos, codigo_invitacion
                        FROM eventos
                        WHERE id = ?
                        FOR UPDATE
                        """,
                statement -> statement.setLong(1, id), JdbcEventDao::mapEvent);
    }

    @Override
    public Optional<Event> findByInvitationCode(String invitationCode) {
        return queryOne("""
                        SELECT id, tipo_id, anfitrion_id, nombre, fecha_inicio, hora_revelado,
                            max_fotos, codigo_invitacion
                        FROM eventos
                        WHERE codigo_invitacion = ?
                        """,
                statement -> statement.setString(1, invitationCode), JdbcEventDao::mapEvent);
    }

    @Override
    public List<Event> findAll() {
        return query("""
                        SELECT id, tipo_id, anfitrion_id, nombre, fecha_inicio, hora_revelado,
                            max_fotos, codigo_invitacion
                        FROM eventos
                        ORDER BY id
                        """,
                statement -> { }, JdbcEventDao::mapEvent);
    }

    @Override
    public Event create(Event event) {
        long id = insertAndReturnId(
                """
                        INSERT INTO eventos (tipo_id, anfitrion_id, nombre, fecha_inicio, hora_revelado,
                            max_fotos, codigo_invitacion)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """,
                statement -> {
                    statement.setLong(1, event.typeId());
                    statement.setLong(2, event.hostId());
                    statement.setString(3, event.name());
                    setDateTime(statement, 4, event.startsAt());
                    setDateTime(statement, 5, event.revealsAt());
                    statement.setInt(6, event.maxPhotos());
                    statement.setString(7, event.invitationCode());
                }
        );
        return findById(id).orElseThrow(() -> new DataAccessException("No se pudo recuperar el evento creado.", null));
    }

    @Override
    public Event update(Event event) {
        executeUpdate(
                """
                        UPDATE eventos
                        SET tipo_id = ?, anfitrion_id = ?, nombre = ?, fecha_inicio = ?, hora_revelado = ?,
                            max_fotos = ?, codigo_invitacion = ?
                        WHERE id = ?
                        """,
                statement -> {
                    statement.setLong(1, event.typeId());
                    statement.setLong(2, event.hostId());
                    statement.setString(3, event.name());
                    setDateTime(statement, 4, event.startsAt());
                    setDateTime(statement, 5, event.revealsAt());
                    statement.setInt(6, event.maxPhotos());
                    statement.setString(7, event.invitationCode());
                    statement.setLong(8, event.id());
                }
        );
        return findById(event.id()).orElseThrow(
                () -> new EntityNotFoundException("Evento no existe: " + event.id() + "."));
    }

    @Override
    public boolean deleteById(Long id) {
        return executeUpdate("DELETE FROM eventos WHERE id = ?", statement -> statement.setLong(1, id)) > 0;
    }

    private static Event mapEvent(ResultSet resultSet) throws SQLException {
        return new Event(
                resultSet.getLong("id"),
                resultSet.getLong("tipo_id"),
                resultSet.getLong("anfitrion_id"),
                resultSet.getString("nombre"),
                readDateTime(resultSet, "fecha_inicio"),
                readDateTime(resultSet, "hora_revelado"),
                resultSet.getInt("max_fotos"),
                resultSet.getString("codigo_invitacion")
        );
    }
}