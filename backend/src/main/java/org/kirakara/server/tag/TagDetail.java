package org.kirakara.server.tag;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record TagDetail(TagView tag, List<Alias> aliases) {

    public TagDetail {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }

    @Schema(name = "TagAliasView")
    public record Alias(String id, String alias) {
    }
}
