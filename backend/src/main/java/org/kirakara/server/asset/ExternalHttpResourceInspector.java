package org.kirakara.server.asset;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import org.kirakara.server.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
class ExternalHttpResourceInspector {

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    StoredObjectMetadata inspect(String rawUri) {
        URI uri = validatePublicUri(rawUri);
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(10))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .header("User-Agent", "Kirakara-Server/asset-check")
                .build();
        try {
            HttpResponse<Void> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw invalid("外部资源 HEAD 检查返回 HTTP " + response.statusCode());
            }
            long size = response.headers().firstValueAsLong("Content-Length")
                    .orElseThrow(() -> invalid("外部资源没有可信的 Content-Length"));
            String mimeType = response.headers()
                    .firstValue("Content-Type")
                    .orElse("application/octet-stream");
            return new StoredObjectMetadata(size, mimeType, null);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw invalid("外部资源检查被中断");
        } catch (IOException exception) {
            throw new ApiException(
                    HttpStatus.BAD_GATEWAY,
                    "external_resource_unreachable",
                    "无法读取外部资源元数据");
        }
    }

    URI validatePublicUri(String rawUri) {
        try {
            URI uri = new URI(rawUri.strip());
            String scheme = uri.getScheme();
            if (scheme == null
                    || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    || uri.getHost() == null
                    || uri.getUserInfo() != null
                    || uri.getQuery() != null
                    || uri.getFragment() != null) {
                throw invalid("外部资源必须是无用户信息、查询参数和片段的 HTTP(S) URL");
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local")) {
                throw invalid("外部资源不能指向本机或内网地址");
            }
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (!isPublic(address)) {
                    throw invalid("外部资源不能指向本机、内网或保留地址");
                }
            }
            return uri;
        } catch (URISyntaxException exception) {
            throw invalid("外部资源 URL 格式无效");
        } catch (UnknownHostException exception) {
            throw invalid("外部资源域名无法解析");
        }
    }

    private boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = Byte.toUnsignedInt(bytes[0]);
            int second = Byte.toUnsignedInt(bytes[1]);
            int third = Byte.toUnsignedInt(bytes[2]);
            return !(first == 0
                    || first == 10
                    || first == 100 && second >= 64 && second <= 127
                    || first == 127
                    || first == 169 && second == 254
                    || first == 172 && second >= 16 && second <= 31
                    || first == 192 && second == 0
                    || first == 192 && second == 168
                    || first == 198 && (second == 18 || second == 19)
                    || first == 198 && second == 51 && third == 100
                    || first == 203 && second == 0 && third == 113
                    || first >= 224);
        }
        if (address instanceof Inet6Address) {
            int first = Byte.toUnsignedInt(bytes[0]);
            return (first & 0xfe) != 0xfc
                    && !(Byte.toUnsignedInt(bytes[0]) == 0x20
                            && Byte.toUnsignedInt(bytes[1]) == 0x01
                            && Byte.toUnsignedInt(bytes[2]) == 0x0d
                            && Byte.toUnsignedInt(bytes[3]) == 0xb8);
        }
        return false;
    }

    private ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_external_resource", message);
    }
}
