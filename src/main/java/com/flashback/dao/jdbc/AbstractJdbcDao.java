package com.flashback.dao.jdbc;

import com.flashback.exception.DataAccessException;
import com.flashback.exception.DuplicateKeyException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public abstract class AbstractJdbcDao {
    private final Connection connection;

    protected AbstractJdbcDao(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
    }

    protected <T> Optional<T> queryOne(String sql, StatementBinder binder, RowMapper<T> mapper) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapper.map(resultSet)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw translate(exception);
        }
    }

    protected <T> List<T> query(String sql, StatementBinder binder, RowMapper<T> mapper) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<T> results = new ArrayList<>();
                while (resultSet.next()) {
                    results.add(mapper.map(resultSet));
                }
                return results;
            }
        } catch (SQLException exception) {
            throw translate(exception);
        }
    }

    protected int executeUpdate(String sql, StatementBinder binder) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            return statement.executeUpdate();
        } catch (SQLException exception) {
            throw translate(exception);
        }
    }

    protected long insertAndReturnId(String sql, StatementBinder binder) {
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            binder.bind(statement);
            if (statement.executeUpdate() != 1) {
                throw new DataAccessException("La inserción JDBC no creó exactamente una fila.");
            }
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new DataAccessException("La inserción JDBC no devolvió la clave generada.");
                }
                return keys.getLong(1);
            }
        } catch (SQLException exception) {
            throw translate(exception);
        }
    }

    protected static LocalDateTime readDateTime(ResultSet resultSet, String columnName) throws SQLException {
        return resultSet.getObject(columnName, LocalDateTime.class);
    }

    protected static void setDateTime(PreparedStatement statement, int index, LocalDateTime value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.TIMESTAMP);
        } else {
            statement.setObject(index, value);
        }
    }

    protected static void setNullableLong(PreparedStatement statement, int index, Long value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }

    private DataAccessException translate(SQLException exception) {
        if (exception.getErrorCode() == 1062 || "23505".equals(exception.getSQLState())) {
            return new DuplicateKeyException("La operación viola una clave única.", exception);
        }
        return new DataAccessException("Error al acceder a los datos.", exception);
    }

    @FunctionalInterface
    protected interface StatementBinder {
        void bind(PreparedStatement statement) throws SQLException;
    }

    @FunctionalInterface
    protected interface RowMapper<T> {
        T map(ResultSet resultSet) throws SQLException;
    }
}