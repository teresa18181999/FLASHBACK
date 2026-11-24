package com.flashback.filter;

import com.flashback.controller.ApiJson;
import com.flashback.dto.UserDto;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public final class AdminRoleFilter implements Filter {
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        Object principal = httpRequest.getAttribute(AuthenticationFilter.CURRENT_USER_ATTRIBUTE);
        if (!(principal instanceof UserDto user)) {
            ApiJson.writeError(httpResponse, 401, "AUTHENTICATION_REQUIRED", "Debes iniciar sesión.");
            return;
        }
        if (!"ADMIN".equals(user.role())) {
            ApiJson.writeError(httpResponse, 403, "ADMIN_REQUIRED", "Se requiere el rol ADMIN.");
            return;
        }
        chain.doFilter(request, response);
    }
}
