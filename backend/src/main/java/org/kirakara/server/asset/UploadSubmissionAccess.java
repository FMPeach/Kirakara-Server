package org.kirakara.server.asset;

import org.kirakara.server.submission.SubmissionType;

record UploadSubmissionAccess(
        SubmissionType type,
        String status,
        boolean ownedBySubmitter,
        boolean assignedToReviewer) {}
