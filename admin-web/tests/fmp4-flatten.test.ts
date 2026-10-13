import { describe, expect, it } from 'vitest';
import { prepareMp4FastStart } from '../src/features/assets/mp4-faststart';

type Bytes = Uint8Array<ArrayBuffer>;

function ascii(value: string): Bytes {
  const result = new Uint8Array(value.length);
  [...value].forEach((character, index) => {
    result[index] = character.charCodeAt(0);
  });
  return result;
}

function uint16(value: number): Bytes {
  const result = new Uint8Array(2);
  new DataView(result.buffer).setUint16(0, value);
  return result;
}

function uint32(value: number): Bytes {
  const result = new Uint8Array(4);
  new DataView(result.buffer).setUint32(0, value);
  return result;
}

function int32(value: number): Bytes {
  const result = new Uint8Array(4);
  new DataView(result.buffer).setInt32(0, value);
  return result;
}

function box(type: string, ...parts: Uint8Array[]): Bytes {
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

function fullBox(type: string, version: number, flags: number, ...parts: Uint8Array[]): Bytes {
  return box(type, new Uint8Array([
    version,
    (flags >>> 16) & 0xff,
    (flags >>> 8) & 0xff,
    flags & 0xff,
  ]), ...parts);
}

function fragmentedFixture(): File {
  const ftyp = box('ftyp', ascii('isom'), uint32(0x200), ascii('isom'), ascii('iso6'));
  const mvhd = fullBox(
    'mvhd', 0, 0,
    uint32(0), uint32(0), uint32(1000), uint32(0), new Uint8Array(80),
  );
  const tkhd = fullBox(
    'tkhd', 0, 7,
    uint32(0), uint32(0), uint32(1), uint32(0), uint32(0), new Uint8Array(60),
  );
  const mdhd = fullBox(
    'mdhd', 0, 0,
    uint32(0), uint32(0), uint32(1000), uint32(0), uint16(0), uint16(0),
  );
  const hdlr = fullBox(
    'hdlr', 0, 0,
    uint32(0), ascii('vide'), new Uint8Array(12), ascii('Video'), new Uint8Array([0]),
  );
  const sampleEntry = box('avc1', new Uint8Array(78));
  const stsd = fullBox('stsd', 0, 0, uint32(1), sampleEntry);
  const emptyTable = (type: string) => fullBox(type, 0, 0, uint32(0));
  const stbl = box(
    'stbl',
    stsd,
    emptyTable('stts'),
    emptyTable('stsc'),
    fullBox('stsz', 0, 0, uint32(0), uint32(0)),
    emptyTable('stco'),
  );
  const trak = box('trak', tkhd, box('mdia', mdhd, hdlr, box('minf', stbl)));
  const trex = fullBox(
    'trex', 0, 0,
    uint32(1), uint32(1), uint32(1000), uint32(3), uint32(0x0101_0000),
  );
  const moov = box('moov', mvhd, trak, box('mvex', trex));
  const tfhd = fullBox(
    'tfhd', 0, 0x020038,
    uint32(1), uint32(1000), uint32(3), uint32(0x0101_0000),
  );
  const tfdt = fullBox('tfdt', 0, 0, uint32(0));
  const makeMoof = (dataOffset: number) => box(
    'moof',
    fullBox('mfhd', 0, 0, uint32(1)),
    box('traf', tfhd, tfdt, fullBox(
      'trun', 0, 0x000005,
      uint32(2), int32(dataOffset), uint32(0x0200_0000),
    )),
  );
  const provisional = makeMoof(0);
  const moof = makeMoof(provisional.byteLength + 8);
  const mdat = box('mdat', new Uint8Array([1, 2, 3, 4, 5, 6]));
  return new File([ftyp, moov, moof, mdat], 'fragmented.mp4', { type: 'video/mp4' });
}

function topLevelBoxes(data: Uint8Array): Array<{ type: string; start: number; size: number }> {
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  const result: Array<{ type: string; start: number; size: number }> = [];
  let offset = 0;
  while (offset < data.byteLength) {
    const size = view.getUint32(offset);
    result.push({
      type: String.fromCharCode(...data.slice(offset + 4, offset + 8)),
      start: offset,
      size,
    });
    offset += size;
  }
  return result;
}

function findType(data: Uint8Array, type: string): number {
  const marker = ascii(type);
  return data.findIndex((_, index) => (
    index + marker.length <= data.length
    && marker.every((value, inner) => data[index + inner] === value)
  ));
}

describe('fragmented MP4 flattening', () => {
  it('rebuilds fragment samples into an ordinary faststart MP4', async () => {
    const input = fragmentedFixture();
    const output = await prepareMp4FastStart(input);
    const data = new Uint8Array(await output.arrayBuffer());
    const top = topLevelBoxes(data);
    const mdat = top.find((entry) => entry.type === 'mdat');
    const stcoType = findType(data, 'stco');
    const firstChunkOffset = new DataView(data.buffer, data.byteOffset, data.byteLength)
      .getUint32(stcoType + 12);

    expect(output).not.toBe(input);
    expect(top.map((entry) => entry.type)).toEqual(['ftyp', 'moov', 'mdat']);
    expect(findType(data, 'moof')).toBe(-1);
    expect(findType(data, 'mvex')).toBe(-1);
    expect(firstChunkOffset).toBe(mdat!.start + 8);
    expect([...data.slice(mdat!.start + 8, mdat!.start + mdat!.size)])
      .toEqual([1, 2, 3, 4, 5, 6]);
  });
});
