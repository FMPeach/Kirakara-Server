import { describe, expect, it } from 'vitest';
import { parseKrlProject, selectActiveLines } from '../src/features/player/project';
import type { SubmissionReviewDetailView } from '../src/features/reviews/api';
import { buildReviewPreviewSources } from '../src/features/reviews/preview';

function detail(
  submissionFiles: SubmissionReviewDetailView['submission']['files'],
  currentAssets: NonNullable<SubmissionReviewDetailView['currentSong']>['assets'] = [],
): SubmissionReviewDetailView {
  return {
    submission: {
      submission: {
        id: '10',
        submitterId: '20',
        submitterName: '投稿者',
        type: currentAssets.length > 0 ? 'UPDATE_SONG' : 'NEW_SONG',
        title: '测试歌曲',
        artistLine: '测试歌手',
        status: 'REVIEWING',
      },
      artists: [],
      categories: [],
      tags: [],
      searchHints: [],
      files: submissionFiles,
      validation: {
        validForSubmit: true,
        issues: [],
        unmatchedArtistKeywords: [],
        pendingArtistNames: [],
        pendingTagNames: [],
        missingResourceTypes: [],
      },
    },
    currentSong: currentAssets.length > 0
      ? {
          id: '30',
          title: '线上歌曲',
          artistLine: '线上歌手',
          status: 'PUBLISHED',
          currentRevisionId: '40',
          playCount: 0,
          artistRefs: [],
          categoryIds: [],
          tags: [],
          searchHints: [],
          assets: currentAssets,
        }
      : undefined,
    actions: [],
  };
}

const currentAsset = (type: string, uri = `/media/current/${type}`) => ({
  id: `current-${type}`,
  type,
  uri,
  version: 1,
  size: 1,
  state: 'READY',
});
const submittedAsset = (type: string, state = 'READY') => ({
  id: `submitted-${type}`,
  type,
  provider: 'local',
  uri: `/media/submitted/${type}`,
  originalFilename: `${type}.bin`,
  size: 1,
  state,
});

describe('review preview sources', () => {
  it('uses only ready submitted assets for a new song', () => {
    const sources = buildReviewPreviewSources(detail([
      submittedAsset('video'),
      submittedAsset('vocal'),
      submittedAsset('inst', 'UPLOADING'),
    ]));

    expect(sources).toHaveLength(1);
    expect(sources[0].label).toBe('本次投稿');
    expect(sources[0].assets.video?.origin).toBe('SUBMISSION');
    expect(sources[0].assets.inst).toBeUndefined();
  });

  it('overlays replacements while retaining unchanged online resources', () => {
    const sources = buildReviewPreviewSources(detail(
      [submittedAsset('inst')],
      [
        currentAsset('video'),
        currentAsset('vocal'),
        currentAsset('inst'),
        currentAsset('krl'),
      ],
    ));

    expect(sources.map((source) => source.key)).toEqual(['proposed', 'current']);
    expect(sources[0].assets.video?.origin).toBe('CURRENT');
    expect(sources[0].assets.inst?.origin).toBe('SUBMISSION');
    expect(sources[0].assets.inst?.uri).toBe('/api/manage/media/submitted/inst');
    expect(sources[1].assets.inst?.uri).toBe('/api/manage/media/current/inst');
  });

  it('keeps external object storage URLs unchanged', () => {
    const sources = buildReviewPreviewSources(detail([
      submittedAsset('video'),
      {
        ...submittedAsset('vocal'),
        uri: 'https://media.example.test/submissions/10/vocal.m4a',
      },
    ]));

    expect(sources[0].assets.video?.uri)
      .toBe('/api/manage/media/submitted/video');
    expect(sources[0].assets.vocal?.uri)
      .toBe('https://media.example.test/submissions/10/vocal.m4a');
  });
});

describe('KRL preview project', () => {
  it('loads config blocks and selects the active lyric line', () => {
    const project = parseKrlProject(`config {
      "line1X": 96,
      "indicatorEnabled": false,
    }

    [00:01:00]Ki[00:01:50]ra[00:02:00]`);

    expect(project.config.line1X).toBe(96);
    expect(project.lyrics).toHaveLength(1);
    expect(project.lyrics[0].chars.map((character) => character.text).join('')).toBe('Kira');
    expect(selectActiveLines(project, 1.25).line1).toBe(project.lyrics[0]);
  });
});
