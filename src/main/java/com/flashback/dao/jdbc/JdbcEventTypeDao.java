package com.flashback.dao.jdbc;

import com.flashback.dao.EventTypeDao;
import com.flashback.exception.DataAccessException;
import com.flashback.exception.EntityNotFoundException;
import com.flashback.model.EventType;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class JdbcEventTypeDao extends AbstractJdbcDao implements EventTypeDao {
    public JdbcEventTypeDao(Connection connection) {
        super(connection);
    }

    @Override
    public Optional<EventType> findById(Long id) {
        return queryOne("SELECT id, nombre FROM tipos_evento WHERE id = ?",
                statement -> statement.setLong(1, id), JdbcEventTypeDao::mapEventType);
    }

    @Override
    public List<EventType> findAll() {
        return query("SELECT id, nombre FROM tipos_evento ORDER BY id",
                statement -> { }, JdbcEventTypeDao::mapEventType);
    }

    @Override
    public EventType create(EventType eventType) {
        long id = insertAndReturnId("INSERT INTO tipos_evento (nombre) VALUES (?)",
                statement -> statement.setString(1, eventType.name()));
        return findById(id).orElseThrow(() -> new DataAccessException("No se pudo recuperar el tipo de evento creado.", null));
    }

    @Override
    public EventType update(EventType eventType) {
        executeUpdate("UPDATE tipos_evento SET nombre = ? WHERE id = ?", statement -> {
            statement.setString(1, eventType.name());
            statement.setLong(2, eventType.id());
        });
        return findById(eventType.id()).orElseThrow(
                () -> new EntityNotFoundException("Tipo de evento no existe: " + eventType.id() + "."));
    }

    @Override
    public boolean deleteById(Long id) {
        return executeUpdate("DELETE FROM tipos_evento WHERE id = ?", statement -> statement.setLong(1, id)) > 0;
    }

    private static EventType mapEventType(ResultSet resultSet) throws SQLException {
        return new EventType(resultSet.getLong("id"), resultSet.getString("nombre"));
    }
}