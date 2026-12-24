package com.warehouse.slotting.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.warehouse.slotting.dto.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.server.resource.BearerTokenError;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;

import java.io.IOException;

/** Writes the same envelope for failures that occur before MVC, preserving Bearer challenges. */
public final class ApiSecurityErrorWriter {
    private final ObjectMapper json;
    private final BearerTokenAuthenticationEntryPoint entryPoint = new BearerTokenAuthenticationEntryPoint();
    private final BearerTokenAccessDeniedHandler deniedHandler = new BearerTokenAccessDeniedHandler();

    public ApiSecurityErrorWriter(ObjectMapper json) {
        this.json = json;
    }

    public void unauthorized(HttpServletRequest request, HttpServletResponse response,
                             AuthenticationException exception) throws IOException {
        if (response.isCommitted()) return;
        // Keep status and OAuth error code, but never expose token decoder/account details.
        AuthenticationException publicException = exception;
        if (exception instanceof OAuth2AuthenticationException oauth) {
            OAuth2Error error = oauth.getError();
            OAuth2Error sanitized = error instanceof BearerTokenError bearer
                    ? new BearerTokenError(bearer.getErrorCode(), bearer.getHttpStatus(), null, null)
                    : new OAuth2Error(error.getErrorCode());
            publicException = new OAuth2AuthenticationException(sanitized);
        }
        entryPoint.commence(request, response, publicException);
        write(request, response);
    }

    public void forbidden(HttpServletRequest request, HttpServletResponse response,
                          AccessDeniedException exception) throws IOException {
        if (response.isCommitted()) return;
        deniedHandler.handle(request, response, exception);
        write(request, response);
    }

    private void write(HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpStatusCode status = HttpStatusCode.valueOf(response.getStatus());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        // Keep the response and security headers chosen by Spring's Bearer handlers.
        json.writeValue(response.getOutputStream(), ApiErrorResponse.create(request, status,
                ApiErrorResponse.statusCode(status), ApiErrorResponse.safeMessage(status)));
    }
}
