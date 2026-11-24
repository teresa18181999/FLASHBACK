package com.flashback.dao.jdbc;

import com.flashback.dao.ParticipantDao;
import com.flashback.exception.EntityNotFoundException;
import com.flashback.model.Participant;
import com.flashback.model.ParticipantId;
import com.flashback.model.ParticipantStatus;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class JdbcParticipantDao extends AbstractJdbcDao implements ParticipantDao {
    public JdbcParticipantDao(Connection connection) {
        super(connection);
    }

    @Override
    public Optional<Participant> findById(ParticipantId id) {
        return queryOne("""
                        SELECT evento_id, usuario_id, estado, disparos_realizados, fecha_union
                        FROM participantes
                        WHERE evento_id = ? AND usuario_id = ?
                        """,
                statement -> {
                    statement.setLong(1, id.eventId());
                    statement.setLong(2, id.userId());
                }, JdbcParticipantDao::mapParticipant);
    }

    @Override
    public Optional<Participant> findByIdForUpdate(ParticipantId id) {
        return queryOne("""
                        SELECT evento_id, usuario_id, estado, disparos_realizados, fecha_union
                        FROM participantes
                        WHERE evento_id = ? AND usuario_id = ?
                        FOR UPDATE
                        """,
                statement -> {
                    statement.setLong(1, id.eventId());
                    statement.setLong(2, id.userId());
                }, JdbcParticipantDao::mapParticipant);
    }

    @Override
    public List<Participant> findAll() {
        return query("""
                        SELECT evento_id, usuario_id, estado, disparos_realizados, fecha_union
                        FROM participantes
                        ORDER BY evento_id, usuario_id
                        """,
                statement -> { }, JdbcParticipantDao::mapParticipant);
    }

    @Override
    public List<Participant> findByEventId(long eventId) {
        return query("""
                        SELECT evento_id, usuario_id, estado, disparos_realizados, fecha_union
                        FROM participantes
                        WHERE evento_id = ?
                        ORDER BY usuario_id
                        """,
                statement -> statement.setLong(1, eventId), JdbcParticipantDao::mapParticipant);
    }

    @Override
    public Participant create(Participant participant) {
        executeUpdate("""
                        INSERT INTO participantes (evento_id, usuario_id, estado, disparos_realizados, fecha_union)
                        VALUES (?, ?, ?, ?, ?)
                        """,
                statement -> {
                    statement.setLong(1, participant.eventId());
                    statement.setLong(2, participant.userId());
                    statement.setString(3, participant.status().name());
                    statement.setInt(4, participant.shotsTaken());
                    setDateTime(statement, 5, participant.joinedAt());
                });
        return participant;
    }

    @Override
    public Participant update(Participant participant) {
        executeUpdate("""
                        UPDATE participantes
                        SET estado = ?, disparos_realizados = ?, fecha_union = ?
                        WHERE evento_id = ? AND usuario_id = ?
                        """,
                statement -> {
                    statement.setString(1, participant.status().name());
                    statement.setInt(2, participant.shotsTaken());
                    setDateTime(statement, 3, participant.joinedAt());
                    statement.setLong(4, participant.eventId());
                    statement.setLong(5, participant.userId());
                });
        ParticipantId id = new ParticipantId(participant.eventId(), participant.userId());
        return findById(id).orElseThrow(() -> new EntityNotFoundException("Participación no existe: " + id + "."));
    }

    @Override
    public boolean deleteById(ParticipantId id) {
        return executeUpdate("DELETE FROM participantes WHERE evento_id = ? AND usuario_id = ?", statement -> {
            statement.setLong(1, id.eventId());
            statement.setLong(2, id.userId());
        }) > 0;
    }

    private static Participant mapParticipant(ResultSet resultSet) throws SQLException {
        return new Participant(
                resultSet.getLong("evento_id"),
                resultSet.getLong("usuario_id"),
                ParticipantStatus.valueOf(resultSet.getString("estado")),
                resultSet.getInt("disparos_realizados"),
                readDateTime(resultSet, "fecha_union")
        );
    }
}