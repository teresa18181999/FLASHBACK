package com.flashback.config;

import com.flashback.storage.SeedPhotoInitializer;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

import java.io.IOException;

@WebListener
public final class ApplicationStartupListener implements ServletContextListener {
    @Override
    public void contextInitialized(ServletContextEvent event) {
        try {
            AppConfig appConfig = AppConfig.fromEnvironment();
            SeedPhotoInitializer.copyMissingPhotos(appConfig.getUploadsDirectory());
        } catch (IOException | IllegalStateException exception) {
            throw new IllegalStateException("No se pudieron preparar las imágenes de prueba.", exception);
        }
    }
}