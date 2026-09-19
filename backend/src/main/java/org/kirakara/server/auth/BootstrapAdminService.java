package org.kirakara.server.auth;

import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BootstrapAdminService {

    private final UserRepository userRepository;
    private final UserAdminService userAdminService;

    public BootstrapAdminService(
            UserRepository userRepository, UserAdminService userAdminService) {
        this.userRepository = userRepository;
        this.userAdminService = userAdminService;
    }

    @Transactional
    public boolean createIfDatabaseHasNoUsers(
            String username, String displayName, String password) {
        if (userRepository.countUsers() != 0) {
            return false;
        }
        userAdminService.createAccount(username, displayName, password, Set.of(Role.ADMIN));
        return true;
    }
}
