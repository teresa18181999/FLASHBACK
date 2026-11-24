package com.flashback.dao;

import com.flashback.model.Vote;
import com.flashback.model.VoteId;

import java.util.List;

public interface VoteDao extends CrudDao<VoteId, Vote> {
    List<Vote> findByEventId(long eventId);
}