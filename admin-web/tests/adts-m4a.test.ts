import { describe, expect, it } from 'vitest';
import { prepareAdtsAacAsM4a } from '../src/features/assets/adts-m4a';
import { prepareSubmissionMedia } from '../src/features/assets/media-preparation';

function adtsFrame(
  payload: number[],
  samplingFrequencyIndex = 4,
  channelConfiguration = 2,
): Uint8Array<ArrayBuffer> {
  const frameLength = 7 + payload.length;
  const profile = 1;
  return new Uint8Array([
    0xff,
    0xf1,
    (profile << 6) | (samplingFrequencyIndex << 2) | (channelConfiguration >>> 2),
    ((channelConfiguration & 3) << 6) | ((frameLength >>> 11) & 3),
    (frameLength >>> 3) & 0xff,
    ((frameLength & 7) << 5) | 0x1f,
    0xfc,
    ...payload,
  ]);
}

function topLevelTypes(bytes: Uint8Array): string[] {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const types: string[] = [];
  let offset = 0;
  while (offset < bytes.byteLength) {
    const size32 = view.getUint32(offset);
    const type = String.fromCharCode(...bytes.slice(offset + 4, offset + 8));
    types.push(type);
    if (size32 === 1) {
      offset += Number(view.getBigUint64(offset + 8));
    } else {
      offset += size32;
    }
  }
  return types;
}

function findType(bytes: Uint8Array, type: string): number {
  const marker = [...type].map((character) => character.charCodeAt(0));
  return bytes.findIndex((_, index) => (
    index + marker.length <= bytes.length
    && marker.every((value, inner) => bytes[index + inner] === value)
  ));
}

describe('ADTS AAC to M4A preparation', () => {
  it('writes a non-fragmented M4A and strips ADTS headers', async () => {
    const payloads = [[1, 2, 3], [4, 5], [6, 7, 8, 9]];
    const input = new File(
      payloads.map((payload) => adtsFrame(payload)),
      'voice.aac',
      { type: 'audio/aac' },
    );

    const output = await prepareAdtsAacAsM4a(input);
    const bytes = new Uint8Array(await output.arrayBuffer());
    const mdatType = findType(bytes, 'mdat');

    expect(output.name).toBe('voice.m4a');
    expect(output.type).toBe('audio/mp4');
    expect(topLevelTypes(bytes)).toEqual(['ftyp', 'moov', 'mdat']);
    expect(findType(bytes, 'moof')).toBe(-1);
    expect(findType(bytes, 'mvex')).toBe(-1);
    expect([...bytes.slice(mdatType + 4)]).toEqual(payloads.flat());
  });

  it('rejects changing ADTS configurations and truncated frames', async () => {
    const changing = new File([
      adtsFrame([1], 4),
      adtsFrame([2], 3),
    ], 'changing.aac');
    await expect(prepareAdtsAacAsM4a(changing)).rejects.toThrow('编码配置不一致');

    const complete = adtsFrame([1, 2, 3]);
    const truncated = new File([complete.slice(0, complete.byteLength - 1)], 'broken.aac');
    await expect(prepareAdtsAacAsM4a(truncated)).rejects.toThrow('截断帧');
  });

  it('only transforms .aac audio uploads', async () => {
    const m4a = new File([new Uint8Array([1, 2, 3])], 'already.m4a', { type: 'audio/mp4' });
    const mp3NamedAac = new File([new Uint8Array([1, 2, 3])], 'wrong.aac', {
      type: 'audio/mpeg',
    });

    expect(await prepareSubmissionMedia('vocal', m4a)).toBe(m4a);
    await expect(prepareSubmissionMedia('inst', mp3NamedAac)).rejects.toThrow('ADTS');
  });
});
