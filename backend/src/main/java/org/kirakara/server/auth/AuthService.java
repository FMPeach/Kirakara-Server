package org.kirakara.server.auth;

import java.util.Optional;
import java.util.UUID;
import org.kirakara.server.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final UserSessionService sessionService;
    private final PasswordEncoder passwordEncoder;
    private final String dummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            UserSessionService sessionService,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.sessionService = sessionService;
        this.passwordEncoder = passwordEncoder;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public LoginResult login(LoginRequest request, Optional<String> previousToken) {
        Optional<UserRepository.UserAccount> account = userRepository.findByNormalizedUsername(
                UsernameNormalizer.normalize(request.username()));
        String storedHash = account.map(UserRepository.UserAccount::passwordHash)
                .orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), storedHash);
        if (account.isEmpty()
                || !passwordMatches
                || account.get().status() != UserStatus.ACTIVE
                || account.get().roles().isEmpty()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "login_failed", "用户名或密码错误");
        }

        previousToken.ifPresent(sessionService::revoke);
        AuthenticatedUser user = account.get().principal();
        return new LoginResult(user, sessionService.create(user.id()));
    }

    public record LoginResult(AuthenticatedUser user, String token) {
    }
}
