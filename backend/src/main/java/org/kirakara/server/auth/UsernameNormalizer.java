package org.kirakara.server.auth;

import java.text.Normalizer;
import java.util.Locale;

final class UsernameNormalizer {

    private UsernameNormalizer() {
    }

    static String normalize(String username) {
        return Normalizer.normalize(username.trim(), Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT);
    }
}
