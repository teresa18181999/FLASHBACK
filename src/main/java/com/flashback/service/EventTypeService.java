package com.flashback.service;

import com.flashback.dto.EventTypeDto;

import java.util.List;
import java.util.Objects;

public final class EventTypeService {
    private final TransactionManager transactionManager;

    public EventTypeService(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
    }

    public List<EventTypeDto> list() {
        return transactionManager.execute(daos -> daos.eventTypes().findAll().stream()
                .map(type -> new EventTypeDto(type.id(), type.name())).toList());
    }
}
