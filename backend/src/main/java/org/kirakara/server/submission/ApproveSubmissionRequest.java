package org.kirakara.server.submission;

import jakarta.validation.constraints.Size;

public record ApproveSubmissionRequest(@Size(max = 2000) String message) {
}
