package org.kirakara.server.auth;

import java.util.Set;
import org.kirakara.server.common.api.ApiException;
import org.kirakara.server.common.api.PageResponse;
import org.kirakara.server.common.api.PublicId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAdminService {

    private final UserRepository userRepository;
    private final UserSessionService sessionService;
    private final PasswordEncoder passwordEncoder;

    public UserAdminService(
            UserRepository userRepository,
            UserSessionService sessionService,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.sessionService = sessionService;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserSummary> findPage(
            String query, UserStatus status, int page, int pageSize) {
        return userRepository.findPage(query, status, page, pageSize);
    }

    @Transactional
    public UserSummary create(CreateUserRequest request) {
        long id = createAccount(
                request.username(),
                request.displayName(),
                request.password(),
                request.roles());
        return findSummary(id);
    }

    @Transactional
    public UserSummary update(String publicId, UpdateUserRequest request) {
        long id = PublicId.parse(publicId);
        UserRepository.UserAccount existing = require(id);
        boolean removingLastAdmin = existing.status() == UserStatus.ACTIVE
                && existing.roles().contains(Role.ADMIN)
                && (request.status() != UserStatus.ACTIVE || !request.roles().contains(Role.ADMIN))
                && userRepository.countActiveAdmins() <= 1;
        if (removingLastAdmin) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "last_admin_required", "不能禁用或移除最后一个管理员");
        }

        userRepository.update(id, request.displayName().trim(), request.status());
        userRepository.replaceRoles(id, request.roles());
        if (request.status() == UserStatus.DISABLED) {
            sessionService.revokeAll(id);
        }
        return findSummary(id);
    }

    @Transactional
    public void resetPassword(String publicId, ResetPasswordRequest request) {
        long id = PublicId.parse(publicId);
        require(id);
        userRepository.updatePassword(id, passwordEncoder.encode(request.password()));
        sessionService.revokeAll(id);
    }

    @Transactional
    public long createAccount(
            String username, String displayName, String password, Set<Role> roles) {
        if (roles == null || roles.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "roles_required", "用户至少需要一个角色");
        }
        String cleanUsername = username.trim();
        try {
            long id = userRepository.create(
                    cleanUsername,
                    UsernameNormalizer.normalize(cleanUsername),
                    passwordEncoder.encode(password),
                    displayName.trim(),
                    UserStatus.ACTIVE);
            userRepository.replaceRoles(id, roles);
            return id;
        } catch (DuplicateKeyException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "username_exists", "用户名已存在");
        }
    }

    private UserRepository.UserAccount require(long id) {
        return userRepository.findById(id).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "user_not_found", "用户不存在"));
    }

    private UserSummary findSummary(long id) {
        return userRepository.findSummaryById(id).orElseThrow(() -> new ApiException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "user_read_failed",
                        "用户已创建但读取失败"));
    }
}
