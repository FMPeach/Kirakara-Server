package org.kirakara.server.submission;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record SubmissionValidation(
        boolean validForSubmit,
        List<Issue> issues,
        List<String> unmatchedArtistKeywords,
        List<String> pendingArtistNames,
        List<String> pendingTagNames,
        List<String> missingResourceTypes) {

    public SubmissionValidation {
        issues = List.copyOf(issues);
        unmatchedArtistKeywords = List.copyOf(unmatchedArtistKeywords);
        pendingArtistNames = List.copyOf(pendingArtistNames);
        pendingTagNames = List.copyOf(pendingTagNames);
        missingResourceTypes = List.copyOf(missingResourceTypes);
    }

    @Schema(name = "SubmissionValidationIssue")
    public record Issue(String level, String code, String field, String message) {
    }
}
