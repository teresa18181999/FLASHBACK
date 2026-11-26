package com.flashback.config;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class Utf8ConfigurationTest {
    @Test
    void seedImportSetsClientEncodingBeforeInserts() throws Exception {
        String sql = Files.readString(Path.of("db", "init.sql"), StandardCharsets.UTF_8);
        assertTrue(sql.contains("SET NAMES utf8mb4;"));
        assertTrue(sql.indexOf("SET NAMES utf8mb4;") < sql.indexOf("INSERT INTO"));
        assertTrue(sql.contains("Lucía García"));
    }
}