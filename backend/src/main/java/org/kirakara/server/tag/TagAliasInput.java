package org.kirakara.server.tag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TagAliasInput(
        @NotBlank
                @Size(max = 100)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "别名不能包含控制字符")
                String alias) {
}
