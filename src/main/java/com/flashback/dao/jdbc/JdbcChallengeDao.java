package com.flashback.dao.jdbc;

import com.flashback.dao.ChallengeDao;
import com.flashback.exception.DataAccessException;
import com.flashback.exception.EntityNotFoundException;
import com.flashback.model.Challenge;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class JdbcChallengeDao extends AbstractJdbcDao implements ChallengeDao {
    public JdbcChallengeDao(Connection connection) {
        super(connection);
    }

    @Override
    public Optional<Challenge> findById(Long id) {
        return queryOne("SELECT id, evento_id, descripcion FROM retos WHERE id = ?",
                statement -> statement.setLong(1, id), JdbcChallengeDao::mapChallenge);
    }

    @Override
    public List<Challenge> findAll() {
        return query("SELECT id, evento_id, descripcion FROM retos ORDER BY id",
                statement -> { }, JdbcChallengeDao::mapChallenge);
    }

    @Override
    public List<Challenge> findByEventId(long eventId) {
        return query("SELECT id, evento_id, descripcion FROM retos WHERE evento_id = ? ORDER BY id",
                statement -> statement.setLong(1, eventId), JdbcChallengeDao::mapChallenge);
    }

    @Override
    public Challenge create(Challenge challenge) {
        long id = insertAndReturnId("INSERT INTO retos (evento_id, descripcion) VALUES (?, ?)", statement -> {
            statement.setLong(1, challenge.eventId());
            statement.setString(2, challenge.description());
        });
        return findById(id).orElseThrow(() -> new DataAccessException("No se pudo recuperar el reto creado."));
    }

    @Override
    public Challenge update(Challenge challenge) {
        executeUpdate("UPDATE retos SET evento_id = ?, descripcion = ? WHERE id = ?", statement -> {
            statement.setLong(1, challenge.eventId());
            statement.setString(2, challenge.description());
            statement.setLong(3, challenge.id());
        });
        return findById(challenge.id()).orElseThrow(
                () -> new EntityNotFoundException("Reto no existe: " + challenge.id() + "."));
    }

    @Override
    public boolean deleteById(Long id) {
        return executeUpdate("DELETE FROM retos WHERE id = ?", statement -> statement.setLong(1, id)) > 0;
    }

    private static Challenge mapChallenge(ResultSet resultSet) throws SQLException {
        return new Challenge(resultSet.getLong("id"), resultSet.getLong("evento_id"),
                resultSet.getString("descripcion"));
    }
}