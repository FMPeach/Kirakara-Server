package org.kirakara.server.tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record TagMutationRequest(
        @NotBlank
                @Size(max = 100)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "标签不能包含控制字符")
                String name,
        @NotNull TagStatus status,
        @NotNull @Size(max = 50) List<@Valid TagAliasInput> aliases) {

    public TagMutationRequest {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }
}
