package com.flashback.dao.jdbc;

import com.flashback.dao.ReportDao;
import com.flashback.exception.DataAccessException;
import com.flashback.exception.EntityNotFoundException;
import com.flashback.model.Report;
import com.flashback.model.ReportStatus;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class JdbcReportDao extends AbstractJdbcDao implements ReportDao {

    public JdbcReportDao(Connection connection) {
        super(connection);
    }

    @Override
    public Optional<Report> findById(Long id) {
        return queryOne("""
                        SELECT id, foto_id, usuario_id, motivo, estado, fecha
                        FROM reportes
                        WHERE id = ?
                        """,
                statement -> statement.setLong(1, id), JdbcReportDao::mapReport);
    }

    @Override
    public List<Report> findAll() {
        return query("""
                        SELECT id, foto_id, usuario_id, motivo, estado, fecha
                        FROM reportes
                        ORDER BY id
                        """,
                statement -> { }, JdbcReportDao::mapReport);
    }

    @Override
    public List<Report> findByStatus(ReportStatus status) {
        return query("""
                        SELECT id, foto_id, usuario_id, motivo, estado, fecha
                        FROM reportes
                        WHERE estado = ?
                        ORDER BY fecha, id
                        """,
                statement -> statement.setString(1, status.name()), JdbcReportDao::mapReport);
    }

    @Override
    public Report create(Report report) {
        long id = insertAndReturnId("""
                        INSERT INTO reportes (foto_id, usuario_id, motivo, estado, fecha)
                        VALUES (?, ?, ?, ?, ?)
                        """,
                statement -> {
                    statement.setLong(1, report.photoId());
                    statement.setLong(2, report.userId());
                    statement.setString(3, report.reason());
                    statement.setString(4, report.status().name());
                    setDateTime(statement, 5, report.createdAt());
                });
        return findById(id).orElseThrow(() -> new DataAccessException("No se pudo recuperar el reporte creado."));
    }

    @Override
    public Report update(Report report) {
        executeUpdate("""
                        UPDATE reportes
                        SET foto_id = ?, usuario_id = ?, motivo = ?, estado = ?, fecha = ?
                        WHERE id = ?
                        """,
                statement -> {
                    statement.setLong(1, report.photoId());
                    statement.setLong(2, report.userId());
                    statement.setString(3, report.reason());
                    statement.setString(4, report.status().name());
                    setDateTime(statement, 5, report.createdAt());
                    statement.setLong(6, report.id());
                });
        return findById(report.id()).orElseThrow(
                () -> new EntityNotFoundException("Reporte no existe: " + report.id() + "."));
    }

    @Override
    public boolean deleteById(Long id) {
        return executeUpdate("DELETE FROM reportes WHERE id = ?", statement -> statement.setLong(1, id)) > 0;
    }

    private static Report mapReport(ResultSet resultSet) throws SQLException {
        return new Report(
                resultSet.getLong("id"),
                resultSet.getLong("foto_id"),
                resultSet.getLong("usuario_id"),
                resultSet.getString("motivo"),
                ReportStatus.valueOf(resultSet.getString("estado")),
                readDateTime(resultSet, "fecha")
        );
    }
}