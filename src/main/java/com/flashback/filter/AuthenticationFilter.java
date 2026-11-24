package com.flashback.filter;

import com.flashback.config.ApplicationServices;
import com.flashback.controller.ApiJson;
import com.flashback.dto.UserDto;
import com.flashback.service.ServiceException;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

public final class AuthenticationFilter implements Filter {
    public static final String USER_ID_ATTRIBUTE = AuthenticationFilter.class.getName() + ".userId";
    public static final String CURRENT_USER_ATTRIBUTE = AuthenticationFilter.class.getName() + ".currentUser";
    private ApplicationServices services;

    @Override
    public void init(FilterConfig filterConfig) {
        Object value = filterConfig.getServletContext().getAttribute(ApplicationServices.class.getName());
        if (!(value instanceof ApplicationServices applicationServices)) {
            throw new IllegalStateException("No se inicializaron los servicios de Flashback.");
        }
        services = applicationServices;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        String path = httpRequest.getPathInfo();
        if (isPublic(path)) {
            chain.doFilter(request, response);
            return;
        }

        HttpSession session = httpRequest.getSession(false);
        Object value = session == null ? null : session.getAttribute(USER_ID_ATTRIBUTE);
        if (!(value instanceof Number userId)) {
            if (isSessionCheck(path)) {
                chain.doFilter(request, response);
            } else {
                ApiJson.writeError(httpResponse, 401, "AUTHENTICATION_REQUIRED", "Debes iniciar sesión.");
            }
            return;
        }

        try {
            UserDto user = services.authService().getCurrentUser(userId.longValue());
            httpRequest.setAttribute(CURRENT_USER_ATTRIBUTE, user);
            chain.doFilter(request, response);
        } catch (ServiceException error) {
            if (session != null) {
                session.invalidate();
            }
            if ("USER_BLOCKED".equals(error.code())) {
                ApiJson.writeError(httpResponse, 403, error.code(), error.getMessage());
            } else {
                ApiJson.writeError(httpResponse, 401, "SESSION_INVALID", "La sesión ya no es válida.");
            }
        } catch (RuntimeException error) {
            httpRequest.getServletContext().log("Fallo inesperado al validar la sesión.", error);
            ApiJson.writeError(httpResponse, 500, "INTERNAL_ERROR", "Se produjo un error inesperado.");
        }
    }

    static boolean isPublic(String path) {
        return "/auth/register".equals(path) || "/auth/login".equals(path) || "/auth/logout".equals(path);
    }

    private static boolean isSessionCheck(String path) {
        return "/auth/session".equals(path);
    }
}
