package com.flashback.service;

import com.flashback.dao.ChallengeDao;
import com.flashback.dao.EventDao;
import com.flashback.dao.EventTypeDao;
import com.flashback.dao.ParticipantDao;
import com.flashback.dao.PhotoDao;
import com.flashback.dao.ReportDao;
import com.flashback.dao.UserDao;
import com.flashback.dao.VoteDao;

public record DaoContext(
        UserDao users,
        EventTypeDao eventTypes,
        EventDao events,
        ParticipantDao participants,
        ChallengeDao challenges,
        PhotoDao photos,
        VoteDao votes,
        ReportDao reports
) {
}
