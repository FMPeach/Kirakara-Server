import { describe, expect, it } from 'vitest';
import { parseKrlProject, selectVisibleLines } from '../src/features/player/project';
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
    expect(selectVisibleLines(project, 1.25)).toEqual([project.lyrics[0]]);
  });

  it('keeps supplementary-plane lyric characters in one token', () => {
    const project = parseKrlProject('[00:01:00]𠀀[00:02:00]');

    expect(project.lyrics[0].chars).toHaveLength(1);
    expect(project.lyrics[0].chars[0].text).toBe('𠀀');
  });

  it('parses explicit pages and returns all visible rows in layout order', () => {
    const project = parseKrlProject(`config {
      "indicatorEnabled": false
    }

    【>LR】[00:01:00]左[00:02:00]
    [00:01:00]右[00:02:00]
    【>LRC】[00:08:00]上[00:09:00]
    [00:08:00]中[00:09:00]
    [00:08:00]下[00:09:00]`);

    expect(project.lyrics.slice(0, 2).map((line) => line.displayRow)).toEqual([2, 3]);
    expect(project.lyrics.slice(0, 2).map((line) => line.alignment)).toEqual(['L', 'R']);
    expect(project.lyrics.slice(2).map((line) => line.displayRow)).toEqual([1, 2, 3]);
    expect(selectVisibleLines(project, 1.5)).toEqual(project.lyrics.slice(0, 2));
    expect(selectVisibleLines(project, 8.5)).toEqual(project.lyrics.slice(2));
  });

  it('falls back only the invalid page section to the legacy pair layout', () => {
    const project = parseKrlProject(`config {
      "indicatorEnabled": false
    }

    【>LX】[00:01:00]甲[00:02:00]
    [00:01:00]乙[00:02:00]
    【>LR】[00:08:00]丙[00:09:00]
    [00:08:00]丁[00:09:00]`);

    expect(project.lyrics.slice(0, 2).map((line) => line.alignment)).toEqual(['L', 'R']);
    expect(project.lyrics.slice(2).map((line) => line.alignment)).toEqual(['L', 'R']);
  });
});
