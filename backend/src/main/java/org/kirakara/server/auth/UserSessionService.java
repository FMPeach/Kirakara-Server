package org.kirakara.server.auth;

import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserSessionService {

    private static final int TOKEN_ATTEMPTS = 3;

    private final UserSessionRepository sessionRepository;
    private final UserRepository userRepository;
    private final SessionTokenService tokenService;
    private final SecurityProperties properties;

    public UserSessionService(
            UserSessionRepository sessionRepository,
            UserRepository userRepository,
            SessionTokenService tokenService,
            SecurityProperties properties) {
        this.sessionRepository = sessionRepository;
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.properties = properties;
    }

    @Transactional
    public String create(long userId) {
        sessionRepository.deleteExpired();
        Instant expiresAt = Instant.now().plus(properties.getSessionTimeout());
        for (int attempt = 0; attempt < TOKEN_ATTEMPTS; attempt++) {
            String token = tokenService.generate();
            try {
                sessionRepository.create(userId, tokenService.hash(token), expiresAt);
                return token;
            } catch (DuplicateKeyException ignored) {
                // An astronomically unlikely collision is safe to retry.
            }
        }
        throw new IllegalStateException("Unable to allocate a unique session token");
    }

    @Transactional
    public Optional<AuthenticatedUser> authenticate(String token) {
        if (!tokenService.looksValid(token)) {
            return Optional.empty();
        }
        String tokenHash = tokenService.hash(token);
        Optional<UserSessionRepository.SessionRecord> session =
                sessionRepository.findActive(tokenHash);
        if (session.isEmpty()) {
            sessionRepository.deleteByHash(tokenHash);
            return Optional.empty();
        }
        Optional<AuthenticatedUser> user = userRepository.findById(session.get().userId())
                .filter(account -> account.status() == UserStatus.ACTIVE)
                .map(UserRepository.UserAccount::principal);
        if (user.isEmpty()) {
            sessionRepository.deleteByHash(tokenHash);
            return Optional.empty();
        }
        sessionRepository.touch(tokenHash);
        return user;
    }

    @Transactional
    public void revoke(String token) {
        if (tokenService.looksValid(token)) {
            sessionRepository.deleteByHash(tokenService.hash(token));
        }
    }

    @Transactional
    public void revokeAll(long userId) {
        sessionRepository.deleteByUserId(userId);
    }
}
