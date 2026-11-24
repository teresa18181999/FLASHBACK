package com.flashback.dao;

import com.flashback.model.Event;

import java.util.Optional;

public interface EventDao extends CrudDao<Long, Event> {
    Optional<Event> findByInvitationCode(String invitationCode);

    Optional<Event> findByIdForUpdate(long id);
}