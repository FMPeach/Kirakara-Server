package org.kirakara.server.submission;

import java.util.List;
import org.kirakara.server.song.SongDetail;

public record SubmissionReviewDetail(
        SubmissionDetail submission,
        SongDetail currentSong,
        SongDetail publishedSong,
        List<ReviewActionView> actions) {

    public SubmissionReviewDetail {
        actions = List.copyOf(actions);
    }
}
