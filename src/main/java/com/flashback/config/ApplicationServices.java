package com.flashback.config;

import com.flashback.service.AccountService;
import com.flashback.service.AdminService;
import com.flashback.service.AuthService;
import com.flashback.service.ChallengeService;
import com.flashback.service.EventService;
import com.flashback.service.EventTypeService;
import com.flashback.service.PhotoService;
import com.flashback.service.VoteService;

public record ApplicationServices(
        DatabasePool databasePool,
        AuthService authService,
        AccountService accountService,
        EventTypeService eventTypeService,
        EventService eventService,
        PhotoService photoService,
        VoteService voteService,
        ChallengeService challengeService,
        AdminService adminService
) implements AutoCloseable {
    @Override
    public void close() {
        databasePool.close();
    }
}
