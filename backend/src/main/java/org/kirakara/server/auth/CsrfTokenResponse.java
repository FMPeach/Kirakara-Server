package org.kirakara.server.auth;

public record CsrfTokenResponse(String headerName, String parameterName, String token) {
}
