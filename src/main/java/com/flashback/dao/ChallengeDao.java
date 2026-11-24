package com.flashback.dao;

import com.flashback.model.Challenge;

import java.util.List;

public interface ChallengeDao extends CrudDao<Long, Challenge> {
    List<Challenge> findByEventId(long eventId);
}