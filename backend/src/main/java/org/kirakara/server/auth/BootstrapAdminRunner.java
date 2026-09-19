package org.kirakara.server.auth;

import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class BootstrapAdminRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminRunner.class);
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9._-]{3,64}");

    private final SecurityProperties properties;
    private final BootstrapAdminService bootstrapService;

    public BootstrapAdminRunner(
            SecurityProperties properties, BootstrapAdminService bootstrapService) {
        this.properties = properties;
        this.bootstrapService = bootstrapService;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        SecurityProperties.BootstrapAdmin bootstrap = properties.getBootstrapAdmin();
        if (!bootstrap.isEnabled()) {
            return;
        }
        validate(bootstrap);
        String displayName = bootstrap.getDisplayName().isBlank()
                ? bootstrap.getUsername().trim()
                : bootstrap.getDisplayName().trim();
        boolean created = bootstrapService.createIfDatabaseHasNoUsers(
                bootstrap.getUsername().trim(), displayName, bootstrap.getPassword());
        if (created) {
            log.info("Initial administrator created; disable bootstrap configuration now");
        } else {
            log.info("Administrator bootstrap skipped because users already exist");
        }
    }

    private void validate(SecurityProperties.BootstrapAdmin bootstrap) {
        String username = bootstrap.getUsername() == null ? "" : bootstrap.getUsername().trim();
        String password = bootstrap.getPassword() == null ? "" : bootstrap.getPassword();
        String displayName = bootstrap.getDisplayName() == null ? "" : bootstrap.getDisplayName();
        if (!USERNAME.matcher(username).matches()) {
            throw new IllegalStateException(
                    "Bootstrap administrator username must be 3-64 safe characters");
        }
        if (password.length() < 10 || password.length() > 256) {
            throw new IllegalStateException(
                    "Bootstrap administrator password must be 10-256 characters");
        }
        if (displayName.length() > 100) {
            throw new IllegalStateException(
                    "Bootstrap administrator display name must not exceed 100 characters");
        }
    }
}
