package org.kirakara.server.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/manage/auth")
public class AuthController {

    private final AuthService authService;
    private final UserSessionService sessionService;
    private final SessionCookieService cookieService;
    private final CookieCsrfTokenRepository csrfTokenRepository;

    public AuthController(
            AuthService authService,
            UserSessionService sessionService,
            SessionCookieService cookieService,
            CookieCsrfTokenRepository csrfTokenRepository) {
        this.authService = authService;
        this.sessionService = sessionService;
        this.cookieService = cookieService;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    @Operation(operationId = "getCsrfToken", summary = "获取 SPA CSRF 令牌")
    @GetMapping("/csrf")
    public CsrfTokenResponse csrf(@Parameter(hidden = true) CsrfToken token) {
        return new CsrfTokenResponse(
                token.getHeaderName(), token.getParameterName(), token.getToken());
    }

    @Operation(operationId = "login", summary = "登录管理后台")
    @PostMapping("/login")
    public CurrentUserResponse login(
            @Valid @RequestBody LoginRequest loginRequest,
            HttpServletRequest request,
            HttpServletResponse response) {
        AuthService.LoginResult result = authService.login(loginRequest, cookieService.read(request));
        cookieService.write(response, result.token());
        csrfTokenRepository.saveToken(null, request, response);
        return CurrentUserResponse.from(result.user());
    }

    @Operation(operationId = "logout", summary = "注销当前会话")
    @SecurityRequirement(name = "managementSession")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            HttpServletRequest request, HttpServletResponse response) {
        cookieService.read(request).ifPresent(sessionService::revoke);
        cookieService.clear(response);
        csrfTokenRepository.saveToken(null, request, response);
        SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "getCurrentUser", summary = "读取当前登录用户")
    @SecurityRequirement(name = "managementSession")
    @GetMapping("/me")
    public CurrentUserResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
        return CurrentUserResponse.from(user);
    }
}
