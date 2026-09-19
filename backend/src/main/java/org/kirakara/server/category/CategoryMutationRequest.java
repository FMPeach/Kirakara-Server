package org.kirakara.server.category;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CategoryMutationRequest(
        @NotBlank @Pattern(regexp = "song|artist") String type,
        @NotBlank
                @Size(max = 200)
                @Pattern(regexp = "^[^\\p{Cc}]*$", message = "名称不能包含控制字符")
                String name,
        @Size(max = 2000) String note,
        @Min(0) int order,
        @NotNull CategoryStatus status) {
}
