package com.flashback.config;

import com.flashback.dao.jdbc.JdbcUserDao;
import com.flashback.model.User;
import com.flashback.model.UserRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@EnabledIfEnvironmentVariable(named = "MYSQL_UTF8_TEST", matches = "true")
class MySqlUtf8IntegrationTest {
    @Test
    void pooledConnectionPersistsAndReadsUnicode() throws Exception {
        try (DatabasePool pool = new DatabasePool(AppConfig.fromEnvironment());
             Connection connection = pool.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (Statement statement = connection.createStatement();
                     ResultSet result = statement.executeQuery(
                             "SELECT @@character_set_client, @@character_set_connection, @@character_set_results")) {
                    result.next();
                    assertEquals("utf8mb4", result.getString(1));
                    assertEquals("utf8mb4", result.getString(2));
                    assertEquals("utf8mb4", result.getString(3));
                }
                JdbcUserDao users = new JdbcUserDao(connection);
                assertEquals("Lucía García", users.findById(3L).orElseThrow().name());
                User user = users.create(new User(0, "Lucía Núñez 📷", UUID.randomUUID() + "@example.test",
                        "hash", null, UserRole.USUARIO, false, true, true, null));
                assertEquals("Lucía Núñez 📷", users.findById(user.id()).orElseThrow().name());
            } finally {
                connection.rollback();
            }
        }
    }
}