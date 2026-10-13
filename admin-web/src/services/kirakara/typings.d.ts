declare namespace API {
  type activateSongRevisionParams = {
    id: string;
    revisionId: string;
  };

  type ApiErrorResponse = {
    timestamp?: string;
    status?: number;
    code?: string;
    message?: string;
    path?: string;
    violations?: FieldViolation[];
  };

  type approveArtistReviewParams = {
    id: string;
  };

  type approveSubmissionParams = {
    id: string;
  };

  type ApproveSubmissionRequest = {
    message?: string;
  };

  type ArtistAliasInput = {
    alias: string;
    language?: string;
  };

  type ArtistAliasView = {
    id?: string;
    alias?: string;
    language?: string;
  };

  type ArtistDeletePreview = {
    artistId?: string;
    artistName?: string;
    songCount?: number;
    deletable?: boolean;
  };

  type ArtistDetail = {
    artist?: ArtistSummary;
    aliases?: ArtistAliasView[];
  };

  type ArtistKeywordMatch = {
    keyword?: string;
    recommendedArtistId?: string;
    suggestions?: ArtistSuggestion[];
  };

  type ArtistMatchResult = {
    submission?: SubmissionDetail;
    keywordMatches?: ArtistKeywordMatch[];
  };

  type ArtistMutationRequest = {
    name: string;
    type: string;
    note?: string;
    avatarUri?: string;
    status: "ACTIVE" | "PENDING" | "DISABLED";
    aliases: ArtistAliasInput[];
    categoryIds: string[];
  };

  type ArtistRef = {
    id?: string;
    role?: string;
    display?: boolean;
    order?: number;
  };

  type ArtistReviewDecisionRequest = {
    name: string;
    type: string;
    note?: string;
    message?: string;
  };

  type ArtistReviewSummary = {
    id?: string;
    artistId?: string;
    name?: string;
    type?: string;
    note?: string;
    artistStatus?: string;
    status?: string;
    submitterId?: string;
    submitterName?: string;
    reviewerId?: string;
    reviewerName?: string;
    reviewerMessage?: string;
    createdAt?: string;
    reviewedAt?: string;
  };

  type ArtistSongReference = {
    id?: string;
    title?: string;
    artistLine?: string;
    status?: string;
    primaryArtist?: boolean;
    relatedArtist?: boolean;
    credited?: boolean;
  };

  type ArtistSuggestion = {
    id?: string;
    name?: string;
    type?: string;
    status?: string;
    matchType?: string;
    matchedText?: string;
  };

  type ArtistSummary = {
    id?: string;
    name?: string;
    type?: string;
    note?: string;
    avatarUri?: string;
    status?: string;
    categoryIds?: string[];
  };

  type Asset = {
    id?: string;
    type?: string;
    uri?: string;
    version?: number;
    mimeType?: string;
    size?: number;
    hash?: string;
    state?: string;
  };

  type AssetView = {
    id?: string;
    type?: string;
    version?: number;
    mimeType?: string;
    size?: number;
    sha256?: string;
    state?: string;
    locations?: LocationView[];
  };

  type AuditLogView = {
    id?: string;
    actorUserId?: string;
    actorUsername?: string;
    actorDisplayName?: string;
    action?: string;
    entityType?: string;
    entityId?: string;
    summary?: string;
    createdAt?: string;
  };

  type beginSongEditParams = {
    songId: string;
  };

  type cancelSongDeletionParams = {
    id: string;
  };

  type CategoryDeletePreview = {
    category?: CategoryView;
    usageCount?: number;
    submissionCount?: number;
  };

  type CategoryMergePreview = {
    source?: CategoryView;
    target?: CategoryView;
    sourceUsageCount?: number;
    targetUsageCount?: number;
    overlappingUsageCount?: number;
    movedUsageCount?: number;
    sourceSubmissionCount?: number;
    targetSubmissionCount?: number;
    overlappingSubmissionCount?: number;
    movedSubmissionCount?: number;
  };

  type CategoryMergeRequest = {
    targetId: string;
  };

  type CategoryMutationRequest = {
    type: string;
    name: string;
    note?: string;
    order?: number;
    status: "ACTIVE" | "DISABLED";
  };

  type CategoryView = {
    id?: string;
    type?: string;
    name?: string;
    note?: string;
    order?: number;
    status?: string;
    usageCount?: number;
  };

  type ConfirmUploadRequest = {
    uploadId: string;
  };

  type CreateUserRequest = {
    username: string;
    displayName: string;
    password: string;
    roles: ("SUBMITTER" | "REVIEWER" | "ADMIN")[];
  };

  type Credit = {
    name?: string;
    role?: string;
    entityId?: string;
    display?: boolean;
    order?: number;
  };

  type CsrfTokenResponse = {
    headerName?: string;
    parameterName?: string;
    token?: string;
  };

  type CurrentUserResponse = {
    id?: string;
    username?: string;
    displayName?: string;
    roles?: ("SUBMITTER" | "REVIEWER" | "ADMIN")[];
  };

  type deleteArtistParams = {
    id: string;
  };

  type deleteCategoryParams = {
    id: string;
  };

  type deleteSubmissionParams = {
    id: string;
  };

  type deleteTagParams = {
    id: string;
  };

  type FieldViolation = {
    field?: string;
    message?: string;
  };

  type getArtistDeletePreviewParams = {
    id: string;
  };

  type getArtistParams = {
    id: string;
  };

  type getSongParams = {
    id: string;
  };

  type getSubmissionParams = {
    id: string;
  };

  type getSubmissionReviewParams = {
    id: string;
  };

  type getTagParams = {
    id: string;
  };

  type hideSongParams = {
    id: string;
  };

  type listArtistReviewsParams = {
    q?: string;
    status?: "PENDING" | "APPROVED" | "REJECTED";
    page?: number;
    pageSize?: number;
  };

  type listArtistSongReferencesParams = {
    id: string;
    page?: number;
    pageSize?: number;
  };

  type listArtistsParams = {
    q?: string;
    status?: "ACTIVE" | "PENDING" | "DISABLED";
    page?: number;
    pageSize?: number;
  };

  type listAuditLogsParams = {
    q?: string;
    action?: string;
    entityType?: string;
    page?: number;
    pageSize?: number;
  };

  type listCategoriesParams = {
    q?: string;
    type?: string;
    page?: number;
    pageSize?: number;
  };

  type listMySubmissionsParams = {
    q?: string;
    type?: "NEW_SONG" | "EDIT_METADATA" | "REPLACE_MEDIA" | "UPDATE_SONG";
    status?:
      | "DRAFT"
      | "SUBMITTED"
      | "REVIEWING"
      | "APPROVED"
      | "REJECTED"
      | "PUBLISHED";
    page?: number;
    pageSize?: number;
  };

  type listReviewQueueParams = {
    q?: string;
    type?: "NEW_SONG" | "EDIT_METADATA" | "REPLACE_MEDIA" | "UPDATE_SONG";
    status?:
      | "DRAFT"
      | "SUBMITTED"
      | "REVIEWING"
      | "APPROVED"
      | "REJECTED"
      | "PUBLISHED";
    page?: number;
    pageSize?: number;
  };

  type listSongRevisionsParams = {
    id: string;
  };

  type listSongsParams = {
    q?: string;
    status?: string;
    categoryId?: string;
    page?: number;
    pageSize?: number;
  };

  type listTagsParams = {
    q?: string;
    status?: "ACTIVE" | "PENDING" | "MERGED" | "DISABLED";
    page?: number;
    pageSize?: number;
  };

  type listUsersParams = {
    q?: string;
    status?: "ACTIVE" | "DISABLED";
    page?: number;
    pageSize?: number;
  };

  type LocationView = {
    id?: string;
    provider?: string;
    uri?: string;
    priority?: number;
    enabled?: boolean;
  };

  type LoginRequest = {
    username: string;
    password: string;
  };

  type matchSubmissionArtistsParams = {
    id: string;
  };

  type mergeCategoryParams = {
    id: string;
  };

  type mergeTagParams = {
    id: string;
  };

  type PageResponseArtistReviewSummary = {
    items?: ArtistReviewSummary[];
    page?: number;
    pageSize?: number;
    total?: number;
  };

  type PageResponseArtistSongReference = {
    items?: ArtistSongReference[];
    page?: number;
    pageSize?: number;
    total?: number;
  };

  type PageResponseArtistSummary = {
    items?: ArtistSummary[];
    page?: number;
    pageSize?: number;
    total?: number;
  };

  type PageResponseAuditLogView = {
    items?: AuditLogView[];
    page?: number;
    pageSize?: number;
    total?: number;
  };

  type PageResponseCategoryView = {
    items?: CategoryView[];
    page?: number;
    pageSize?: number;
    total?: number;
  };

  type PageResponseSongSummary = {
    items?: SongSummary[];
    page?: number;
    pageSize?: number;
    total?: number;
  };

  type PageResponseSubmissionSummary = {
    items?: SubmissionSummary[];
    page?: number;
    pageSize?: number;
    total?: number;
  };

  type PageResponseTagView = {
    items?: TagView[];
    page?: number;
    pageSize?: number;
    total?: number;
  };

  type PageResponseUserSummary = {
    items?: UserSummary[];
    page?: number;
    pageSize?: number;
    total?: number;
  };

  type PendingArtistRequest = {
    name: string;
  };

  type PreparedUploadResponse = {
    uploadId?: string;
    assetType?: "video" | "vocal" | "inst" | "cover" | "krl";
    provider?: string;
    method?: string;
    uploadUrl?: string;
    transferMode?: "SINGLE" | "CHUNKED";
    chunkSize?: number;
    headers?: Record<string, any>;
    expiresAt?: string;
  };

  type PrepareUploadRequest = {
    submissionId: string;
    assetType: "video" | "vocal" | "inst" | "cover" | "krl";
    originalFilename: string;
    uploadFilename?: string;
    mimeType: string;
    size: number;
  };

  type previewCategoryDeleteParams = {
    id: string;
  };

  type previewCategoryMergeParams = {
    id: string;
    targetId: string;
  };

  type previewTagDeleteParams = {
    id: string;
  };

  type previewTagMergeParams = {
    id: string;
    targetId: string;
  };

  type PublicationStatusView = {
    dirty?: boolean;
    publishing?: boolean;
    filesReady?: boolean;
    dirtyAt?: string;
    lastPublishedAt?: string;
    lastError?: string;
    publicBasePath?: string;
    files?: string[];
    rankingSource?: string;
  };

  type RegisterExternalResourceRequest = {
    submissionId: string;
    assetType: "video" | "vocal" | "inst" | "cover" | "krl";
    uri: string;
    originalFilename: string;
  };

  type RejectArtistRequest = {
    message: string;
  };

  type rejectArtistReviewParams = {
    id: string;
  };

  type rejectSubmissionParams = {
    id: string;
  };

  type RejectSubmissionRequest = {
    message: string;
  };

  type reopenSubmissionParams = {
    id: string;
  };

  type requestSongDeletionParams = {
    id: string;
  };

  type ResetPasswordRequest = {
    password: string;
  };

  type resetUserPasswordParams = {
    id: string;
  };

  type restoreSongParams = {
    id: string;
  };

  type ReviewActionView = {
    id?: string;
    reviewerId?: string;
    reviewerName?: string;
    action?: string;
    message?: string;
    createdAt?: string;
  };

  type SongDeletionView = {
    state?: string;
    requestedAt?: string;
    purgeAfter?: string;
    purgedAt?: string;
    attemptCount?: number;
    lastError?: string;
  };

  type SongDetail = {
    id?: string;
    title?: string;
    artistLine?: string;
    primaryArtistId?: string;
    coverColor?: string;
    status?: string;
    currentRevisionId?: string;
    playCount?: number;
    deletion?: SongDeletionView;
    artistRefs?: ArtistRef[];
    credits?: Credit[];
    categoryIds?: string[];
    workIds?: string[];
    tags?: string[];
    searchHints?: string[];
    assets?: Asset[];
  };

  type SongRevisionView = {
    id?: string;
    songId?: string;
    revisionNumber?: number;
    status?: string;
    note?: string;
    createdBy?: string;
    createdByName?: string;
    sourceSubmissionId?: string;
    createdAt?: string;
    publishedAt?: string;
    current?: boolean;
    assets?: AssetView[];
  };

  type SongSummary = {
    id?: string;
    title?: string;
    artistLine?: string;
    primaryArtistId?: string;
    coverColor?: string;
    status?: string;
    playCount?: number;
    deletion?: SongDeletionView;
  };

  type startSubmissionReviewParams = {
    id: string;
  };

  type StorageSettingsUpdateRequest = {
    activeMode: "LOCAL" | "S3";
    publicBaseUri: string;
    localPublicBaseUri?: string;
    s3Endpoint?: string;
    s3Region?: string;
    s3Bucket?: string;
    s3KeyPrefix?: string;
    s3PublicBaseUri?: string;
    s3PathStyle: boolean;
  };

  type StorageSettingsView = {
    activeMode?: "LOCAL" | "S3";
    localRoot?: string;
    publicBaseUri?: string;
    localPublicBaseUri?: string;
    s3Endpoint?: string;
    s3Region?: string;
    s3Bucket?: string;
    s3KeyPrefix?: string;
    s3PublicBaseUri?: string;
    s3PathStyle?: boolean;
    s3CredentialsConfigured?: boolean;
    activeReady?: boolean;
    issues?: string[];
    updatedAt?: string;
  };

  type StorageStatusView = {
    activeMode?: "LOCAL" | "S3";
    provider?: string;
    ready?: boolean;
    issues?: string[];
  };

  type SubmissionArtistInput = {
    artistId: string;
    role: string;
    display?: boolean;
    matchSource: "AUTO" | "USER" | "REVIEWER";
    matchScore?: number;
  };

  type SubmissionArtistView = {
    id?: string;
    name?: string;
    status?: string;
    role?: string;
    display?: boolean;
    order?: number;
    matchSource?: string;
    matchScore?: number;
  };

  type SubmissionCategoryView = {
    id?: string;
    name?: string;
    status?: string;
  };

  type SubmissionCreateRequest = {
    type: "NEW_SONG" | "EDIT_METADATA" | "REPLACE_MEDIA" | "UPDATE_SONG";
    targetSongId?: string;
  };

  type SubmissionDetail = {
    submission?: SubmissionSummary;
    artists?: SubmissionArtistView[];
    categories?: SubmissionCategoryView[];
    tags?: SubmissionTagView[];
    searchHints?: string[];
    files?: SubmissionFileView[];
    validation?: SubmissionValidation;
  };

  type SubmissionDraftRequest = {
    title: string;
    artistLine: string;
    primaryArtistId?: string;
    coverColor?: string;
    submitterMessage?: string;
    artists: SubmissionArtistInput[];
    categoryIds: string[];
    tags: SubmissionTagInput[];
    searchHints: string[];
  };

  type SubmissionFileView = {
    id?: string;
    type?: string;
    provider?: string;
    uri?: string;
    originalFilename?: string;
    mimeType?: string;
    size?: number;
    sha256?: string;
    state?: string;
  };

  type SubmissionReviewDetail = {
    submission?: SubmissionDetail;
    currentSong?: SongDetail;
    publishedSong?: SongDetail;
    actions?: ReviewActionView[];
  };

  type SubmissionReviewUpdateRequest = {
    title: string;
    artistLine: string;
    primaryArtistId?: string;
    coverColor?: string;
    reviewerMessage?: string;
    artists: SubmissionArtistInput[];
    categoryIds: string[];
    tags: SubmissionTagInput[];
    searchHints: string[];
  };

  type SubmissionSummary = {
    id?: string;
    submitterId?: string;
    submitterName?: string;
    targetSongId?: string;
    type?: string;
    title?: string;
    artistLine?: string;
    primaryArtistId?: string;
    coverColor?: string;
    status?: string;
    submitterMessage?: string;
    reviewerMessage?: string;
    reviewerId?: string;
    reviewerName?: string;
    resultSongId?: string;
    publishedRevisionId?: string;
    createdAt?: string;
    updatedAt?: string;
    submittedAt?: string;
    reviewedAt?: string;
  };

  type SubmissionTagInput = {
    tagId: string;
    submittedText: string;
    resolution: "MATCHED" | "NEW_PENDING" | "MERGED" | "REJECTED";
  };

  type SubmissionTagView = {
    id?: string;
    name?: string;
    status?: string;
    submittedText?: string;
    resolution?: string;
    order?: number;
  };

  type SubmissionValidation = {
    validForSubmit?: boolean;
    issues?: SubmissionValidationIssue[];
    unmatchedArtistKeywords?: string[];
    pendingArtistNames?: string[];
    pendingTagNames?: string[];
    missingResourceTypes?: string[];
  };

  type SubmissionValidationIssue = {
    level?: string;
    code?: string;
    field?: string;
    message?: string;
  };

  type submitSubmissionParams = {
    id: string;
  };

  type suggestArtistsParams = {
    q: string;
    limit?: number;
  };

  type suggestTagsParams = {
    q: string;
    limit?: number;
  };

  type SystemStatusResponse = {
    service?: string;
    status?: string;
    time?: string;
  };

  type TagAliasInput = {
    alias: string;
  };

  type TagAliasView = {
    id?: string;
    alias?: string;
  };

  type TagDeletePreview = {
    tag?: TagView;
    songCount?: number;
    submissionCount?: number;
    mergedSourceCount?: number;
  };

  type TagDetail = {
    tag?: TagView;
    aliases?: TagAliasView[];
  };

  type TagMergePreview = {
    source?: TagView;
    target?: TagView;
    sourceSongCount?: number;
    targetSongCount?: number;
    overlappingSongCount?: number;
    movedSongCount?: number;
  };

  type TagMergeRequest = {
    targetId: string;
  };

  type TagMutationRequest = {
    name: string;
    status: "ACTIVE" | "PENDING" | "MERGED" | "DISABLED";
    aliases: TagAliasInput[];
  };

  type TagSuggestion = {
    id?: string;
    name?: string;
    status?: string;
    matchType?: string;
    matchedText?: string;
  };

  type TagView = {
    id?: string;
    name?: string;
    status?: string;
    mergedIntoId?: string;
    mergedIntoName?: string;
    usageCount?: number;
  };

  type updateArtistParams = {
    id: string;
  };

  type updateCategoryParams = {
    id: string;
  };

  type updateSubmissionParams = {
    id: string;
  };

  type updateSubmissionReviewParams = {
    id: string;
  };

  type updateTagParams = {
    id: string;
  };

  type updateUserParams = {
    id: string;
  };

  type UpdateUserRequest = {
    displayName: string;
    status: "ACTIVE" | "DISABLED";
    roles: ("SUBMITTER" | "REVIEWER" | "ADMIN")[];
  };

  type uploadLocalResourceParams = {
    uploadId: string;
  };

  type UserSummary = {
    id?: string;
    username?: string;
    displayName?: string;
    status?: "ACTIVE" | "DISABLED";
    roles?: ("SUBMITTER" | "REVIEWER" | "ADMIN")[];
    createdAt?: string;
    updatedAt?: string;
  };
}
