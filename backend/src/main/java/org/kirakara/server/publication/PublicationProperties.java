package org.kirakara.server.publication;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "kirakara.publication")
public class PublicationProperties {

    private Path outputDirectory = Path.of("var", "catalog");
    private boolean autoPublish = true;
    private boolean retryOnStartup = true;
    private int rankingLimit = 100;

    public Path getOutputDirectory() {
        return outputDirectory;
    }

    public void setOutputDirectory(Path outputDirectory) {
        this.outputDirectory = outputDirectory;
    }

    public boolean isAutoPublish() {
        return autoPublish;
    }

    public void setAutoPublish(boolean autoPublish) {
        this.autoPublish = autoPublish;
    }

    public boolean isRetryOnStartup() {
        return retryOnStartup;
    }

    public void setRetryOnStartup(boolean retryOnStartup) {
        this.retryOnStartup = retryOnStartup;
    }

    public int getRankingLimit() {
        return rankingLimit;
    }

    public void setRankingLimit(int rankingLimit) {
        if (rankingLimit < 1 || rankingLimit > 1000) {
            throw new IllegalArgumentException("rankingLimit must be between 1 and 1000");
        }
        this.rankingLimit = rankingLimit;
    }
}
