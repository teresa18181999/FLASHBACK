package com.flashback.service;

import org.junit.jupiter.api.Test;

import java.sql.Connection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class JdbcTransactionManagerTest {
    @Test
    void commitsWhenServiceOperationSucceeds() throws Exception {
        Connection connection = mock(Connection.class);

        String result = new JdbcTransactionManager(() -> connection).execute(daos -> "committed");

        assertEquals("committed", result);
        verify(connection).setAutoCommit(false);
        verify(connection).commit();
        verify(connection, never()).rollback();
        verify(connection).close();
    }

    @Test
    void rollsBackWhenServiceOperationFails() throws Exception {
        Connection connection = mock(Connection.class);
        IllegalStateException failure = new IllegalStateException("rollback expected");

        assertThrows(IllegalStateException.class,
                () -> new JdbcTransactionManager(() -> connection).execute(daos -> {
                    throw failure;
                }));

        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(connection).close();
    }
}