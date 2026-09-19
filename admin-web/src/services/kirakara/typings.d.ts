declare namespace API {
  type Alias = {
    id?: string;
    alias?: string;
    language?: string;
  };

  type ApiErrorResponse = {
    timestamp?: string;
    status?: number;
    code?: string;
    message?: string;
    path?: string;
    violations?: FieldViolation[];
  };

  type ArtistDetail = {
    artist?: ArtistSummary;
    aliases?: Alias[];
  };

  type ArtistRef = {
    id?: string;
    role?: string;
    display?: boolean;
    order?: number;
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

  type CategoryView = {
    id?: string;
    type?: string;
    name?: string;
    note?: string;
    order?: number;
    status?: string;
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

  type FieldViolation = {
    field?: string;
    message?: string;
  };

  type getArtistParams = {
    id: string;
  };

  type getSongParams = {
    id: string;
  };

  type listArtistsParams = {
    q?: string;
    page?: number;
    pageSize?: number;
  };

  type listCategoriesParams = {
    q?: string;
    type?: string;
    page?: number;
    pageSize?: number;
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
    status?: string;
    page?: number;
    pageSize?: number;
  };

  type listUsersParams = {
    q?: string;
    status?: "ACTIVE" | "DISABLED";
    page?: number;
    pageSize?: number;
  };

  type LoginRequest = {
    username: string;
    password: string;
  };

  type PageResponseArtistSummary = {
    items?: ArtistSummary[];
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

  type ResetPasswordRequest = {
    password: string;
  };

  type resetUserPasswordParams = {
    id: string;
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
    artistRefs?: ArtistRef[];
    credits?: Credit[];
    categoryIds?: string[];
    workIds?: string[];
    tags?: string[];
    searchHints?: string[];
    assets?: Asset[];
  };

  type SongSummary = {
    id?: string;
    title?: string;
    artistLine?: string;
    primaryArtistId?: string;
    coverColor?: string;
    status?: string;
    playCount?: number;
  };

  type SystemStatusResponse = {
    service?: string;
    status?: string;
    time?: string;
  };

  type TagView = {
    id?: string;
    name?: string;
    status?: string;
    mergedIntoId?: string;
  };

  type updateUserParams = {
    id: string;
  };

  type UpdateUserRequest = {
    displayName: string;
    status: "ACTIVE" | "DISABLED";
    roles: ("SUBMITTER" | "REVIEWER" | "ADMIN")[];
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
