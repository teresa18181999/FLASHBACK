package com.flashback.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Properties;

public final class DatabasePool implements AutoCloseable {
    private final HikariDataSource dataSource;

    public DatabasePool(AppConfig appConfig) {
        Objects.requireNonNull(appConfig, "appConfig");

        Properties dataSourceProperties = new Properties();
        dataSourceProperties.setProperty("serverName", appConfig.getDbHost());
        dataSourceProperties.setProperty("port", Integer.toString(appConfig.getDbPort()));
        dataSourceProperties.setProperty("databaseName", appConfig.getDbName());
        dataSourceProperties.setProperty("characterEncoding", "UTF-8");
        dataSourceProperties.setProperty("characterSetResults", "UTF-8");
        dataSourceProperties.setProperty("connectionCollation", "utf8mb4_0900_ai_ci");

        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setPoolName("FlashbackPool");
        hikariConfig.setDataSourceClassName("com.mysql.cj.jdbc.MysqlDataSource");
        hikariConfig.setDataSourceProperties(dataSourceProperties);
        hikariConfig.setUsername(appConfig.getDbUser());
        hikariConfig.setPassword(appConfig.getDbPassword());

        this.dataSource = new HikariDataSource(hikariConfig);
    }

    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
