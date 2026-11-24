package com.flashback.config;

import com.flashback.storage.SeedPhotoInitializer;
import com.flashback.service.AccountService;
import com.flashback.service.AdminService;
import com.flashback.service.AuthService;
import com.flashback.service.ChallengeService;
import com.flashback.service.EventService;
import com.flashback.service.EventTypeService;
import com.flashback.service.JdbcTransactionManager;
import com.flashback.service.PhotoService;
import com.flashback.service.VoteService;
import com.flashback.storage.PrivatePhotoStorage;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

import java.io.IOException;
import java.time.Clock;

@WebListener
public final class ApplicationStartupListener implements ServletContextListener {
    @Override
    public void contextInitialized(ServletContextEvent event) {
        try {
            AppConfig appConfig = AppConfig.fromEnvironment();
            SeedPhotoInitializer.copyMissingPhotos(appConfig.getUploadsDirectory());
            DatabasePool databasePool = new DatabasePool(appConfig);
            JdbcTransactionManager transactions = new JdbcTransactionManager(databasePool);
            PrivatePhotoStorage photoStorage = new PrivatePhotoStorage(appConfig.getUploadsDirectory());
            Clock clock = Clock.systemUTC();
            event.getServletContext().setAttribute(ApplicationServices.class.getName(), new ApplicationServices(
                    databasePool,
                    new AuthService(transactions, clock),
                    new AccountService(transactions, photoStorage, clock),
                    new EventTypeService(transactions),
                    new EventService(transactions, photoStorage, clock),
                    new PhotoService(transactions, photoStorage, clock),
                    new VoteService(transactions, clock),
                    new ChallengeService(transactions, clock),
                    new AdminService(transactions, photoStorage, clock)));
        } catch (IOException | IllegalStateException exception) {
            throw new IllegalStateException("No se pudo inicializar la aplicación Flashback.", exception);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        Object services = event.getServletContext().getAttribute(ApplicationServices.class.getName());
        if (services instanceof ApplicationServices applicationServices) {
            applicationServices.close();
        }
    }
}