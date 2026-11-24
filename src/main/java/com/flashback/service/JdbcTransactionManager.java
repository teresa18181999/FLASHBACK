package com.flashback.service;

import com.flashback.config.DatabasePool;
import com.flashback.dao.jdbc.JdbcChallengeDao;
import com.flashback.dao.jdbc.JdbcEventDao;
import com.flashback.dao.jdbc.JdbcEventTypeDao;
import com.flashback.dao.jdbc.JdbcParticipantDao;
import com.flashback.dao.jdbc.JdbcPhotoDao;
import com.flashback.dao.jdbc.JdbcReportDao;
import com.flashback.dao.jdbc.JdbcUserDao;
import com.flashback.dao.jdbc.JdbcVoteDao;
import com.flashback.exception.DataAccessException;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.Function;

public final class JdbcTransactionManager implements TransactionManager {
    private final ConnectionProvider connectionProvider;

    public JdbcTransactionManager(DatabasePool databasePool) {
        this(Objects.requireNonNull(databasePool, "databasePool")::getConnection);
    }

    public JdbcTransactionManager(ConnectionProvider connectionProvider) {
        this.connectionProvider = Objects.requireNonNull(connectionProvider, "connectionProvider");
    }

    @Override
    public <T> T execute(Function<DaoContext, T> operation) {
        Objects.requireNonNull(operation, "operation");
        try (Connection connection = connectionProvider.getConnection()) {
            connection.setAutoCommit(false);
            try {
                DaoContext daos = new DaoContext(
                        new JdbcUserDao(connection),
                        new JdbcEventTypeDao(connection),
                        new JdbcEventDao(connection),
                        new JdbcParticipantDao(connection),
                        new JdbcChallengeDao(connection),
                        new JdbcPhotoDao(connection),
                        new JdbcVoteDao(connection),
                        new JdbcReportDao(connection)
                );
                T result = operation.apply(daos);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException | Error failure) {
                rollback(connection, failure);
                throw failure;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("No se pudo completar la transacción.", exception);
        }
    }

    private static void rollback(Connection connection, Throwable failure) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }
}
