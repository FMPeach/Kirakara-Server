import { describe, expect, it } from 'vitest';
import {
  isAdtsAudio,
  isExpectedPlaybackInterruption,
  parseAdtsDuration,
  resolvePreviewDuration,
} from '../src/features/player/playback';

function adtsFrame({
  frameLength = 20,
  rawDataBlockCount = 0,
  sampleRateIndex = 4,
}: {
  frameLength?: number;
  rawDataBlockCount?: number;
  sampleRateIndex?: number;
} = {}): Uint8Array {
  const frame = new Uint8Array(frameLength);
  frame[0] = 0xff;
  frame[1] = 0xf1;
  frame[2] = (sampleRateIndex << 2) | 0x01;
  frame[3] = 0x80 | ((frameLength >> 11) & 0x03);
  frame[4] = (frameLength >> 3) & 0xff;
  frame[5] = ((frameLength & 0x07) << 5) | 0x1f;
  frame[6] = 0xfc | rawDataBlockCount;
  return frame;
}

function concatenate(...parts: Uint8Array[]): Uint8Array {
  const result = new Uint8Array(parts.reduce((length, part) => length + part.length, 0));
  let offset = 0;
  parts.forEach((part) => {
    result.set(part, offset);
    offset += part.length;
  });
  return result;
}

describe('ADTS duration probing', () => {
  it('sums the samples from every ADTS frame', () => {
    const audio = concatenate(adtsFrame(), adtsFrame(), adtsFrame());

    expect(parseAdtsDuration(audio)).toBeCloseTo((3 * 1_024) / 44_100, 10);
  });

  it('accounts for multiple raw data blocks in a frame', () => {
    expect(parseAdtsDuration(adtsFrame({ rawDataBlockCount: 2 })))
      .toBeCloseTo((3 * 1_024) / 44_100, 10);
  });

  it('skips a leading ID3v2 tag', () => {
    const id3 = new Uint8Array([
      0x49, 0x44, 0x33, 0x04, 0x00, 0x00, 0x00, 0x00, 0x00, 0x03,
      0x01, 0x02, 0x03,
    ]);

    expect(parseAdtsDuration(concatenate(id3, adtsFrame())))
      .toBeCloseTo(1_024 / 44_100, 10);
  });

  it('rejects data without an ADTS frame', () => {
    expect(() => parseAdtsDuration(new Uint8Array([0x00, 0x01, 0x02])))
      .toThrow('没有可识别的 ADTS 音频帧');
  });

  it('recognizes raw AAC from its MIME type or URI', () => {
    expect(isAdtsAudio('audio/vnd.dlna.adts', '/media/audio')).toBe(true);
    expect(isAdtsAudio(undefined, '/media/vocal.aac?revision=1')).toBe(true);
    expect(isAdtsAudio('audio/mp4', '/media/vocal.m4a')).toBe(false);
  });
});

describe('review player duration authority', () => {
  it('uses the probed audio duration instead of browser and video durations', () => {
    expect(resolvePreviewDuration({
      audioExpected: true,
      audioRequiresProbe: true,
      browserAudioDuration: 2_177.339603,
      probedAudioDuration: 291.115,
      videoDuration: 290,
    })).toBe(291.115);
  });

  it('waits for raw AAC probing instead of exposing a browser estimate', () => {
    expect(resolvePreviewDuration({
      audioExpected: true,
      audioRequiresProbe: true,
      browserAudioDuration: 2_177.339603,
      videoDuration: 291.115,
    })).toBe(0);
  });

  it('uses browser metadata for a containerized audio track', () => {
    expect(resolvePreviewDuration({
      audioExpected: true,
      audioRequiresProbe: false,
      browserAudioDuration: 245.5,
      videoDuration: 200,
    })).toBe(245.5);
  });

  it('falls back to video only when no audio track exists', () => {
    expect(resolvePreviewDuration({
      audioExpected: false,
      audioRequiresProbe: false,
      videoDuration: 291.115,
    })).toBe(291.115);
  });
});

describe('review player playback requests', () => {
  it('ignores an AbortError caused by pausing or replacing playback', () => {
    expect(isExpectedPlaybackInterruption({ name: 'AbortError' }, 3, 3)).toBe(true);
  });

  it('ignores a rejection from an obsolete playback request', () => {
    expect(isExpectedPlaybackInterruption({ name: 'NotSupportedError' }, 2, 3)).toBe(true);
  });

  it('keeps a real failure from the current playback request', () => {
    expect(isExpectedPlaybackInterruption({ name: 'NotSupportedError' }, 3, 3)).toBe(false);
  });
});
