package com.flashback.dao.jdbc;

import com.flashback.dao.VoteDao;
import com.flashback.exception.EntityNotFoundException;
import com.flashback.model.Vote;
import com.flashback.model.VoteId;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class JdbcVoteDao extends AbstractJdbcDao implements VoteDao {
    public JdbcVoteDao(Connection connection) {
        super(connection);
    }

    @Override
    public Optional<Vote> findById(VoteId id) {
        return queryOne("""
                        SELECT evento_id, usuario_id, foto_id, fecha
                        FROM votos
                        WHERE evento_id = ? AND usuario_id = ?
                        """,
                statement -> {
                    statement.setLong(1, id.eventId());
                    statement.setLong(2, id.userId());
                }, JdbcVoteDao::mapVote);
    }

    @Override
    public List<Vote> findAll() {
        return query("""
                        SELECT evento_id, usuario_id, foto_id, fecha
                        FROM votos
                        ORDER BY evento_id, usuario_id
                        """,
                statement -> { }, JdbcVoteDao::mapVote);
    }

    @Override
    public List<Vote> findByEventId(long eventId) {
        return query("""
                        SELECT evento_id, usuario_id, foto_id, fecha
                        FROM votos
                        WHERE evento_id = ?
                        ORDER BY usuario_id
                        """,
                statement -> statement.setLong(1, eventId), JdbcVoteDao::mapVote);
    }

    @Override
    public Vote create(Vote vote) {
        executeUpdate("""
                        INSERT INTO votos (evento_id, usuario_id, foto_id, fecha)
                        VALUES (?, ?, ?, ?)
                        """,
                statement -> {
                    statement.setLong(1, vote.eventId());
                    statement.setLong(2, vote.userId());
                    statement.setLong(3, vote.photoId());
                    setDateTime(statement, 4, vote.castAt());
                });
        return vote;
    }

    @Override
    public Vote update(Vote vote) {
        executeUpdate("""
                        UPDATE votos
                        SET foto_id = ?, fecha = ?
                        WHERE evento_id = ? AND usuario_id = ?
                        """,
                statement -> {
                    statement.setLong(1, vote.photoId());
                    setDateTime(statement, 2, vote.castAt());
                    statement.setLong(3, vote.eventId());
                    statement.setLong(4, vote.userId());
                });
        VoteId id = new VoteId(vote.eventId(), vote.userId());
        return findById(id).orElseThrow(() -> new EntityNotFoundException("Voto no existe: " + id + "."));
    }

    @Override
    public boolean deleteById(VoteId id) {
        return executeUpdate("DELETE FROM votos WHERE evento_id = ? AND usuario_id = ?", statement -> {
            statement.setLong(1, id.eventId());
            statement.setLong(2, id.userId());
        }) > 0;
    }

    private static Vote mapVote(ResultSet resultSet) throws SQLException {
        return new Vote(resultSet.getLong("evento_id"), resultSet.getLong("usuario_id"),
                resultSet.getLong("foto_id"), readDateTime(resultSet, "fecha"));
    }
}