import { describe, expect, it } from 'vitest';
import { prepareMp4FastStart } from '../src/features/assets/mp4-faststart';

function ascii(value: string): Uint8Array<ArrayBuffer> {
  const bytes = new Uint8Array(value.length);
  [...value].forEach((character, index) => {
    bytes[index] = character.charCodeAt(0);
  });
  return bytes;
}

function uint32(value: number): Uint8Array<ArrayBuffer> {
  const bytes = new Uint8Array(4);
  new DataView(bytes.buffer).setUint32(0, value);
  return bytes;
}

function box(type: string, ...parts: Uint8Array<ArrayBuffer>[]): Uint8Array<ArrayBuffer> {
  const size = 8 + parts.reduce((total, part) => total + part.byteLength, 0);
  const result = new Uint8Array(size);
  result.set(uint32(size), 0);
  result.set(ascii(type), 4);
  let offset = 8;
  parts.forEach((part) => {
    result.set(part, offset);
    offset += part.byteLength;
  });
  return result;
}

function stco(offset: number): Uint8Array<ArrayBuffer> {
  return box('stco', uint32(0), uint32(1), uint32(offset));
}

function moovWithOffset(offset: number, fragmented = false): Uint8Array<ArrayBuffer> {
  const table = box('stbl', stco(offset));
  const hierarchy = box('trak', box('mdia', box('minf', table)));
  return box('moov', hierarchy, ...(fragmented ? [box('mvex')] : []));
}

function topLevelTypes(bytes: Uint8Array): string[] {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const types: string[] = [];
  let offset = 0;
  while (offset < bytes.byteLength) {
    const size = view.getUint32(offset);
    types.push(String.fromCharCode(...bytes.slice(offset + 4, offset + 8)));
    offset += size;
  }
  return types;
}

function firstStcoOffset(bytes: Uint8Array): number {
  const marker = ascii('stco');
  const index = bytes.findIndex((_, current) => (
    current + marker.length <= bytes.length
    && marker.every((value, inner) => bytes[current + inner] === value)
  ));
  if (index < 0) {
    throw new Error('missing stco');
  }
  return new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
    .getUint32(index + 12);
}

describe('MP4 faststart preparation', () => {
  it('moves moov before mdat and relocates chunk offsets without copying media bytes', async () => {
    const ftyp = box('ftyp', ascii('isom'), uint32(0), ascii('isom'));
    const mdat = box('mdat', new Uint8Array([1, 2, 3, 4]));
    const originalPayloadOffset = ftyp.byteLength + 8;
    const moov = moovWithOffset(originalPayloadOffset);
    const input = new File([ftyp, mdat, moov], 'song.mp4', { type: 'video/mp4' });

    const output = await prepareMp4FastStart(input);
    const bytes = new Uint8Array(await output.arrayBuffer());

    expect(topLevelTypes(bytes)).toEqual(['ftyp', 'moov', 'mdat']);
    expect(firstStcoOffset(bytes)).toBe(originalPayloadOffset + moov.byteLength);
    expect(output.size).toBe(input.size);
    expect([...bytes.slice(-4)]).toEqual([1, 2, 3, 4]);
  });

  it('keeps an ordinary progressive MP4 unchanged', async () => {
    const ftyp = box('ftyp', ascii('isom'), uint32(0), ascii('isom'));
    const provisionalMoov = moovWithOffset(0);
    const payloadOffset = ftyp.byteLength + provisionalMoov.byteLength + 8;
    const moov = moovWithOffset(payloadOffset);
    const input = new File([ftyp, moov, box('mdat', new Uint8Array([7]))], 'ready.mp4', {
      type: 'video/mp4',
    });

    expect(await prepareMp4FastStart(input)).toBe(input);
  });

  it('rejects an incomplete fragmented initializer without media fragments', async () => {
    const ftyp = box('ftyp', ascii('isom'), uint32(0), ascii('isom'));
    const moov = moovWithOffset(ftyp.byteLength + 8, true);
    const input = new File([ftyp, moov, box('mdat', new Uint8Array([1]))], 'fragmented.mp4', {
      type: 'video/mp4',
    });

    await expect(prepareMp4FastStart(input)).rejects.toThrow('没有媒体片段');
  });

  it('leaves non-MP4 video formats untouched', async () => {
    const input = new File([new Uint8Array([1, 2, 3])], 'clip.webm', { type: 'video/webm' });
    expect(await prepareMp4FastStart(input)).toBe(input);
  });
});
