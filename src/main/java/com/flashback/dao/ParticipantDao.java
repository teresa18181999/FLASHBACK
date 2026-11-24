package com.flashback.dao;

import com.flashback.model.Participant;
import com.flashback.model.ParticipantId;

import java.util.List;

public interface ParticipantDao extends CrudDao<ParticipantId, Participant> {
    List<Participant> findByEventId(long eventId);

    java.util.Optional<Participant> findByIdForUpdate(ParticipantId id);
}