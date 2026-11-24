package com.flashback.service;

import java.util.function.Function;

public interface TransactionManager {
    <T> T execute(Function<DaoContext, T> operation);
}
