import {
  ensureCsrfCookie,
  isHttpStatus,
} from '@/features/auth/api';
import {
  createTag as createTagRequest,
  deleteTag as deleteTagRequest,
  getTag as getTagRequest,
  listTags as listTagsRequest,
  mergeTag as mergeTagRequest,
  previewTagDelete as previewTagDeleteRequest,
  previewTagMerge as previewTagMergeRequest,
  suggestTags as suggestTagsRequest,
  updateTag as updateTagRequest,
} from '@/services/kirakara/tagController';
import {
  resolveTagEntryWith,
  type ResolvedTagEntry,
  type TagSuggestionView,
} from './resolution';

export {
  normalizeTagTerm,
  resolveTagEntryWith,
} from './resolution';
export type {
  ResolvedTagEntry,
  TagSuggestionView,
} from './resolution';

export type TagStatus = 'ACTIVE' | 'PENDING' | 'MERGED' | 'DISABLED';

export interface TagView {
  id: string;
  name: string;
  status: TagStatus;
  mergedIntoId?: string;
  mergedIntoName?: string;
  usageCount: number;
}

export interface TagDetailView {
  tag: TagView;
  aliases: Array<{ id?: string; alias: string }>;
}

export interface TagMutationInput {
  name: string;
  status: Exclude<TagStatus, 'MERGED'>;
  aliases: Array<{ alias: string }>;
}

export interface TagMergePreviewView {
  source: TagView;
  target: TagView;
  sourceSongCount: number;
  targetSongCount: number;
  overlappingSongCount: number;
  movedSongCount: number;
}

export interface TagDeletePreviewView {
  tag: TagView;
  songCount: number;
  submissionCount: number;
  mergedSourceCount: number;
}

function tagStatus(value?: string): TagStatus {
  if (!['ACTIVE', 'PENDING', 'MERGED', 'DISABLED'].includes(value ?? '')) {
    throw new Error('标签响应包含未知状态');
  }
  return value as TagStatus;
}

function toTag(response: API.TagView): TagView {
  if (!response.id || !response.name) {
    throw new Error('标签响应缺少必要字段');
  }
  return {
    id: response.id,
    name: response.name,
    status: tagStatus(response.status),
    mergedIntoId: response.mergedIntoId,
    mergedIntoName: response.mergedIntoName,
    usageCount: response.usageCount ?? 0,
  };
}

function toDetail(response: API.TagDetail): TagDetailView {
  if (!response.tag) {
    throw new Error('标签详情响应缺少主体');
  }
  return {
    tag: toTag(response.tag),
    aliases: (response.aliases ?? []).map((alias) => {
      if (!alias.alias) {
        throw new Error('标签别名响应缺少名称');
      }
      return { id: alias.id, alias: alias.alias };
    }),
  };
}

function toSuggestion(response: API.TagSuggestion): TagSuggestionView {
  if (
    !response.id ||
    !response.name ||
    !response.matchType ||
    !response.matchedText ||
    (response.status !== 'ACTIVE' && response.status !== 'PENDING')
  ) {
    throw new Error('标签建议响应缺少必要字段或包含未知状态');
  }
  return {
    id: response.id,
    name: response.name,
    status: response.status,
    matchType: response.matchType,
    matchedText: response.matchedText,
  };
}

export async function listTags(query: {
  query?: string;
  status?: TagStatus;
  page: number;
  pageSize: number;
}) {
  const response = await listTagsRequest({
    q: query.query || undefined,
    status: query.status,
    page: query.page,
    pageSize: query.pageSize,
  });
  return {
    items: (response.items ?? []).map(toTag),
    page: response.page ?? query.page,
    pageSize: response.pageSize ?? query.pageSize,
    total: response.total ?? 0,
  };
}

export async function getTag(id: string): Promise<TagDetailView> {
  return toDetail(await getTagRequest({ id }));
}

export async function createTag(input: TagMutationInput): Promise<TagDetailView> {
  await ensureCsrfCookie();
  return toDetail(await createTagRequest(input));
}

export async function updateTag(
  id: string,
  input: TagMutationInput,
): Promise<TagDetailView> {
  await ensureCsrfCookie();
  return toDetail(await updateTagRequest({ id }, input));
}

export async function suggestTags(
  query: string,
  limit = 10,
): Promise<TagSuggestionView[]> {
  return (await suggestTagsRequest({ q: query, limit })).map(toSuggestion);
}

export async function previewTagMerge(
  sourceId: string,
  targetId: string,
): Promise<TagMergePreviewView> {
  const response = await previewTagMergeRequest({ id: sourceId, targetId });
  if (!response.source || !response.target) {
    throw new Error('标签合并预览缺少源或目标');
  }
  return {
    source: toTag(response.source),
    target: toTag(response.target),
    sourceSongCount: response.sourceSongCount ?? 0,
    targetSongCount: response.targetSongCount ?? 0,
    overlappingSongCount: response.overlappingSongCount ?? 0,
    movedSongCount: response.movedSongCount ?? 0,
  };
}

export async function mergeTag(
  sourceId: string,
  targetId: string,
): Promise<TagDetailView> {
  await ensureCsrfCookie();
  return toDetail(await mergeTagRequest({ id: sourceId }, { targetId }));
}

export async function previewTagDelete(
  id: string,
): Promise<TagDeletePreviewView> {
  const response = await previewTagDeleteRequest({ id });
  if (!response.tag) {
    throw new Error('标签删除预览缺少主体');
  }
  return {
    tag: toTag(response.tag),
    songCount: response.songCount ?? 0,
    submissionCount: response.submissionCount ?? 0,
    mergedSourceCount: response.mergedSourceCount ?? 0,
  };
}

export async function deleteTag(id: string): Promise<void> {
  await ensureCsrfCookie();
  await deleteTagRequest({ id });
}

function detailAsSuggestion(detail: TagDetailView): TagSuggestionView {
  if (detail.tag.status !== 'ACTIVE' && detail.tag.status !== 'PENDING') {
    throw new Error('新建标签必须为启用或待审核状态');
  }
  return {
    id: detail.tag.id,
    name: detail.tag.name,
    status: detail.tag.status,
    matchType: 'NAME_EXACT',
    matchedText: detail.tag.name,
  };
}

export async function resolveTagEntry(rawTerm: string): Promise<ResolvedTagEntry> {
  const createPending = async (name: string) =>
    detailAsSuggestion(
      await createTag({ name, status: 'PENDING', aliases: [] }),
    );
  try {
    return await resolveTagEntryWith(
      rawTerm,
      (term) => suggestTags(term, 20),
      createPending,
    );
  } catch (error) {
    if (!isHttpStatus(error, 409)) {
      throw error;
    }
    return resolveTagEntryWith(rawTerm, (term) => suggestTags(term, 20), async () => {
      throw error;
    });
  }
}
