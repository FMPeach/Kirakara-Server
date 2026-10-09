package org.kirakara.server.asset;

import java.net.URI;
import java.net.URISyntaxException;
import org.springframework.stereotype.Service;

@Service
public class StoragePublicUriService {

    private final StorageSettingsRepository repository;

    StoragePublicUriService(StorageSettingsRepository repository) {
        this.repository = repository;
    }

    public URI currentBaseUri() {
        return parseAbsoluteHttpUri(repository.get().publicBaseUri(), "公开 Base URL");
    }

    public String resolve(URI publicBaseUri, String locationUri) {
        if (locationUri == null || locationUri.isBlank()) {
            throw new IllegalArgumentException("资源 URI 不能为空");
        }
        try {
            URI candidate = new URI(locationUri.strip());
            URI resolved = candidate.isAbsolute() ? candidate : publicBaseUri.resolve(candidate);
            return validateHttpUri(resolved, "资源 URI").toASCIIString();
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("资源 URI 格式无效", exception);
        }
    }

    private static URI parseAbsoluteHttpUri(String value, String label) {
        try {
            return validateHttpUri(new URI(value), label);
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException(label + "格式无效", exception);
        }
    }

    private static URI validateHttpUri(URI uri, String label) {
        String scheme = uri.getScheme();
        if (!uri.isAbsolute()
                || uri.getHost() == null
                || uri.getUserInfo() != null
                || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException(label + "必须是完整的 HTTP(S) 地址");
        }
        return uri;
    }
}
