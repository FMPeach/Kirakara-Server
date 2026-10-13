const UINT32_MAX = 0xffff_ffff;
const MAX_MOOV_SIZE = 256 * 1024 * 1024;
const MAX_MOOF_SIZE = 64 * 1024 * 1024;
const MAX_BOX_COUNT = 100_000;
const BIGINT_ZERO = BigInt(0);

type Bytes = Uint8Array<ArrayBuffer>;

interface BoxRange {
  type: string;
  start: number;
  size: number;
  headerSize: number;
  end: number;
}

interface FullBoxHeader {
  dataStart: number;
  flags: number;
  version: number;
}

interface TrexDefaults {
  defaultDescriptionIndex: number;
  defaultDuration: number;
  defaultFlags: number;
  defaultSize: number;
}

interface FlatSample {
  compositionOffset: number;
  duration: number;
  flags: number;
  size: number;
}

interface FlatChunk {
  descriptionIndex: number;
  outputOffset: number;
  sampleCount: number;
  size: number;
  sourceStart: number;
  trackId: number;
}

interface TrackTemplate {
  chunks: FlatChunk[];
  firstDecodeTime?: bigint;
  handlerType: string;
  id: number;
  mediaTimescale: number;
  nextDecodeTime?: bigint;
  original: Bytes;
  sampleDescriptionCount: number;
  samples: FlatSample[];
  stsd: Bytes;
}

interface TfhdDefaults {
  baseDataOffset?: number;
  defaultDescriptionIndex: number;
  defaultDuration: number;
  defaultFlags: number;
  defaultSize: number;
  defaultBaseIsMoof: boolean;
  trackId: number;
}

interface TrackTiming {
  delayMovie: bigint;
  mediaDuration: bigint;
  movieDuration: bigint;
}

export type FragmentFlattenProgress = (percent: number) => void;

function bytes(...values: number[]): Bytes {
  return new Uint8Array(values);
}

function ascii(value: string): Bytes {
  const result = new Uint8Array(value.length);
  [...value].forEach((character, index) => {
    result[index] = character.charCodeAt(0);
  });
  return result;
}

function concat(...parts: Uint8Array[]): Bytes {
  const length = parts.reduce((total, part) => total + part.byteLength, 0);
  const result = new Uint8Array(length);
  let offset = 0;
  parts.forEach((part) => {
    result.set(part, offset);
    offset += part.byteLength;
  });
  return result;
}

function uint16(value: number): Bytes {
  if (!Number.isInteger(value) || value < 0 || value > 0xffff) {
    throw new Error('MP4 uint16 数值超出范围');
  }
  const result = new Uint8Array(2);
  new DataView(result.buffer).setUint16(0, value);
  return result;
}

function uint32(value: number): Bytes {
  if (!Number.isInteger(value) || value < 0 || value > UINT32_MAX) {
    throw new Error('MP4 uint32 数值超出范围');
  }
  const result = new Uint8Array(4);
  new DataView(result.buffer).setUint32(0, value);
  return result;
}

function int32(value: number): Bytes {
  if (!Number.isInteger(value) || value < -0x8000_0000 || value > 0x7fff_ffff) {
    throw new Error('MP4 int32 数值超出范围');
  }
  const result = new Uint8Array(4);
  new DataView(result.buffer).setInt32(0, value);
  return result;
}

function uint64(value: bigint): Bytes {
  if (value < BIGINT_ZERO) {
    throw new Error('MP4 uint64 数值超出范围');
  }
  const result = new Uint8Array(8);
  new DataView(result.buffer).setBigUint64(0, value);
  return result;
}

function int64(value: bigint): Bytes {
  const result = new Uint8Array(8);
  new DataView(result.buffer).setBigInt64(0, value);
  return result;
}

function uint32Table(values: number[]): Bytes {
  const result = new Uint8Array(values.length * 4);
  const view = new DataView(result.buffer);
  values.forEach((value, index) => {
    if (!Number.isInteger(value) || value < 0 || value > UINT32_MAX) {
      throw new Error('MP4 表格数值超出 uint32 范围');
    }
    view.setUint32(index * 4, value);
  });
  return result;
}

function uint64Table(values: number[]): Bytes {
  const result = new Uint8Array(values.length * 8);
  const view = new DataView(result.buffer);
  values.forEach((value, index) => {
    if (!Number.isSafeInteger(value) || value < 0) {
      throw new Error('MP4 偏移超出浏览器可安全处理的范围');
    }
    view.setBigUint64(index * 8, BigInt(value));
  });
  return result;
}

function box(type: string, ...parts: Uint8Array[]): Bytes {
  const payloadSize = parts.reduce((total, part) => total + part.byteLength, 0);
  const size = 8 + payloadSize;
  if (type.length !== 4 || size > UINT32_MAX) {
    throw new Error(`MP4 ${type} box 大小无效`);
  }
  return concat(uint32(size), ascii(type), ...parts);
}

function fullBox(
  type: string,
  version: number,
  flags: number,
  ...parts: Uint8Array[]
): Bytes {
  return box(
    type,
    bytes(version, (flags >>> 16) & 0xff, (flags >>> 8) & 0xff, flags & 0xff),
    ...parts,
  );
}

function typeAt(data: Uint8Array, offset: number): string {
  return String.fromCharCode(
    data[offset],
    data[offset + 1],
    data[offset + 2],
    data[offset + 3],
  );
}

function safeNumber(value: bigint, context: string): number {
  if (value < BIGINT_ZERO || value > BigInt(Number.MAX_SAFE_INTEGER)) {
    throw new Error(`${context} 超出浏览器可安全处理的范围`);
  }
  return Number(value);
}

function parseBox(data: Uint8Array, start: number, containerEnd: number): BoxRange {
  if (start < 0 || containerEnd > data.byteLength || containerEnd - start < 8) {
    throw new Error('MP4 box 头不完整');
  }
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  const size32 = view.getUint32(start);
  const type = typeAt(data, start + 4);
  let headerSize = 8;
  let size = size32;
  if (size32 === 1) {
    if (containerEnd - start < 16) {
      throw new Error(`MP4 ${type} 扩展 box 头不完整`);
    }
    headerSize = 16;
    size = safeNumber(view.getBigUint64(start + 8), `MP4 ${type} box`);
  } else if (size32 === 0) {
    size = containerEnd - start;
  }
  if (size < headerSize || start + size > containerEnd) {
    throw new Error(`MP4 ${type} box 大小无效`);
  }
  return { type, start, size, headerSize, end: start + size };
}

function children(data: Uint8Array, parent: BoxRange): BoxRange[] {
  const result: BoxRange[] = [];
  let offset = parent.start + parent.headerSize;
  while (offset < parent.end) {
    if (result.length >= MAX_BOX_COUNT) {
      throw new Error('MP4 box 数量异常，已停止浏览器处理');
    }
    const child = parseBox(data, offset, parent.end);
    result.push(child);
    offset = child.end;
  }
  if (offset !== parent.end) {
    throw new Error(`MP4 ${parent.type} 容器边界无效`);
  }
  return result;
}

function requiredChild(data: Uint8Array, parent: BoxRange, type: string): BoxRange {
  const matches = children(data, parent).filter((child) => child.type === type);
  if (matches.length !== 1) {
    throw new Error(`fMP4 ${parent.type} 中缺少唯一的 ${type}`);
  }
  return matches[0];
}

function fullBoxHeader(data: Uint8Array, range: BoxRange): FullBoxHeader {
  const start = range.start + range.headerSize;
  if (range.end - start < 4) {
    throw new Error(`MP4 ${range.type} full box 不完整`);
  }
  return {
    version: data[start],
    flags: (data[start + 1] << 16) | (data[start + 2] << 8) | data[start + 3],
    dataStart: start + 4,
  };
}

function sliceBox(data: Uint8Array, range: BoxRange): Bytes {
  return data.slice(range.start, range.end);
}

async function readTopLevelBox(file: Blob, start: number): Promise<BoxRange> {
  const header = new Uint8Array(
    await file.slice(start, Math.min(file.size, start + 16)).arrayBuffer(),
  );
  if (header.byteLength < 8) {
    throw new Error('fMP4 顶层 box 头不完整');
  }
  const view = new DataView(header.buffer, header.byteOffset, header.byteLength);
  const size32 = view.getUint32(0);
  const type = typeAt(header, 4);
  let headerSize = 8;
  let size = size32;
  if (size32 === 1) {
    if (header.byteLength < 16) {
      throw new Error(`fMP4 ${type} 扩展 box 头不完整`);
    }
    headerSize = 16;
    size = safeNumber(view.getBigUint64(8), `fMP4 ${type} box`);
  } else if (size32 === 0) {
    size = file.size - start;
  }
  if (size < headerSize || start + size > file.size) {
    throw new Error(`fMP4 ${type} box 超出文件边界`);
  }
  return { type, start, size, headerSize, end: start + size };
}

async function topLevelBoxes(
  file: File,
  onProgress?: FragmentFlattenProgress,
): Promise<BoxRange[]> {
  const result: BoxRange[] = [];
  let offset = 0;
  while (offset < file.size) {
    if (result.length >= MAX_BOX_COUNT) {
      throw new Error('fMP4 顶层 box 数量异常，已停止浏览器处理');
    }
    const current = await readTopLevelBox(file, offset);
    result.push(current);
    offset = current.end;
    onProgress?.(Math.min(15, Math.round((offset / file.size) * 15)));
  }
  return result;
}

function parseMovieTimescale(moov: Bytes, mvhd: BoxRange): number {
  const header = fullBoxHeader(moov, mvhd);
  const view = new DataView(moov.buffer, moov.byteOffset, moov.byteLength);
  const offset = header.version === 1 ? header.dataStart + 16 : header.dataStart + 8;
  if (offset + 4 > mvhd.end) {
    throw new Error('fMP4 mvhd 不完整');
  }
  const timescale = view.getUint32(offset);
  if (timescale === 0) {
    throw new Error('fMP4 mvhd timescale 无效');
  }
  return timescale;
}

function parseTrackId(track: Bytes, tkhd: BoxRange): number {
  const header = fullBoxHeader(track, tkhd);
  const view = new DataView(track.buffer, track.byteOffset, track.byteLength);
  const offset = header.version === 1 ? header.dataStart + 16 : header.dataStart + 8;
  if (offset + 4 > tkhd.end) {
    throw new Error('fMP4 tkhd 不完整');
  }
  return view.getUint32(offset);
}

function parseMediaTimescale(track: Bytes, mdhd: BoxRange): number {
  const header = fullBoxHeader(track, mdhd);
  const view = new DataView(track.buffer, track.byteOffset, track.byteLength);
  const offset = header.version === 1 ? header.dataStart + 16 : header.dataStart + 8;
  if (offset + 4 > mdhd.end) {
    throw new Error('fMP4 mdhd 不完整');
  }
  const timescale = view.getUint32(offset);
  if (timescale === 0) {
    throw new Error('fMP4 mdhd timescale 无效');
  }
  return timescale;
}

function parseHandlerType(track: Bytes, hdlr: BoxRange): string {
  const header = fullBoxHeader(track, hdlr);
  if (header.dataStart + 8 > hdlr.end) {
    throw new Error('fMP4 hdlr 不完整');
  }
  return typeAt(track, header.dataStart + 4);
}

function parseSampleDescriptionCount(stsd: Bytes): number {
  const root = parseBox(stsd, 0, stsd.byteLength);
  const header = fullBoxHeader(stsd, root);
  if (header.dataStart + 4 > root.end) {
    throw new Error('fMP4 stsd 不完整');
  }
  const view = new DataView(stsd.buffer, stsd.byteOffset, stsd.byteLength);
  const count = view.getUint32(header.dataStart);
  let offset = header.dataStart + 4;
  for (let index = 0; index < count; index += 1) {
    const entry = parseBox(stsd, offset, root.end);
    if (entry.type === 'encv' || entry.type === 'enca') {
      throw new Error('暂不支持在浏览器中展平加密 fMP4');
    }
    offset = entry.end;
  }
  if (count === 0 || offset !== root.end) {
    throw new Error('fMP4 stsd 样本描述无效');
  }
  return count;
}

function parseTrackTemplate(moov: Bytes, trak: BoxRange): TrackTemplate {
  const original = sliceBox(moov, trak);
  const root = parseBox(original, 0, original.byteLength);
  const tkhd = requiredChild(original, root, 'tkhd');
  const mdia = requiredChild(original, root, 'mdia');
  const mdhd = requiredChild(original, mdia, 'mdhd');
  const hdlr = requiredChild(original, mdia, 'hdlr');
  const minf = requiredChild(original, mdia, 'minf');
  const stbl = requiredChild(original, minf, 'stbl');
  const stsdRange = requiredChild(original, stbl, 'stsd');
  const stsd = sliceBox(original, stsdRange);
  return {
    chunks: [],
    handlerType: parseHandlerType(original, hdlr),
    id: parseTrackId(original, tkhd),
    mediaTimescale: parseMediaTimescale(original, mdhd),
    original,
    sampleDescriptionCount: parseSampleDescriptionCount(stsd),
    samples: [],
    stsd,
  };
}

function parseTrexDefaults(moov: Bytes, mvex: BoxRange): Map<number, TrexDefaults> {
  const result = new Map<number, TrexDefaults>();
  const view = new DataView(moov.buffer, moov.byteOffset, moov.byteLength);
  children(moov, mvex).filter((child) => child.type === 'trex').forEach((trex) => {
    const header = fullBoxHeader(moov, trex);
    if (header.dataStart + 20 > trex.end) {
      throw new Error('fMP4 trex 不完整');
    }
    const trackId = view.getUint32(header.dataStart);
    if (result.has(trackId)) {
      throw new Error(`fMP4 轨道 ${trackId} 有重复 trex`);
    }
    result.set(trackId, {
      defaultDescriptionIndex: view.getUint32(header.dataStart + 4),
      defaultDuration: view.getUint32(header.dataStart + 8),
      defaultSize: view.getUint32(header.dataStart + 12),
      defaultFlags: view.getUint32(header.dataStart + 16),
    });
  });
  return result;
}

function parseTfhd(
  data: Bytes,
  range: BoxRange,
  defaults: TrexDefaults | undefined,
): TfhdDefaults {
  const header = fullBoxHeader(data, range);
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  let offset = header.dataStart;
  if (offset + 4 > range.end) {
    throw new Error('fMP4 tfhd 不完整');
  }
  const trackId = view.getUint32(offset);
  offset += 4;
  let baseDataOffset: number | undefined;
  let defaultDescriptionIndex = defaults?.defaultDescriptionIndex ?? 1;
  let defaultDuration = defaults?.defaultDuration ?? 0;
  let defaultSize = defaults?.defaultSize ?? 0;
  let defaultFlags = defaults?.defaultFlags ?? 0;
  if ((header.flags & 0x000001) !== 0) {
    if (offset + 8 > range.end) throw new Error('fMP4 tfhd base_data_offset 不完整');
    baseDataOffset = safeNumber(view.getBigUint64(offset), 'fMP4 base_data_offset');
    offset += 8;
  }
  if ((header.flags & 0x000002) !== 0) {
    if (offset + 4 > range.end) throw new Error('fMP4 tfhd sample_description_index 不完整');
    defaultDescriptionIndex = view.getUint32(offset);
    offset += 4;
  }
  if ((header.flags & 0x000008) !== 0) {
    if (offset + 4 > range.end) throw new Error('fMP4 tfhd sample_duration 不完整');
    defaultDuration = view.getUint32(offset);
    offset += 4;
  }
  if ((header.flags & 0x000010) !== 0) {
    if (offset + 4 > range.end) throw new Error('fMP4 tfhd sample_size 不完整');
    defaultSize = view.getUint32(offset);
    offset += 4;
  }
  if ((header.flags & 0x000020) !== 0) {
    if (offset + 4 > range.end) throw new Error('fMP4 tfhd sample_flags 不完整');
    defaultFlags = view.getUint32(offset);
    offset += 4;
  }
  if ((header.flags & 0x010000) !== 0) {
    throw new Error('不支持 duration-is-empty 的 fMP4 轨道片段');
  }
  if (offset !== range.end) {
    throw new Error('fMP4 tfhd 含有无法识别的数据');
  }
  return {
    baseDataOffset,
    defaultBaseIsMoof: (header.flags & 0x020000) !== 0,
    defaultDescriptionIndex,
    defaultDuration,
    defaultFlags,
    defaultSize,
    trackId,
  };
}

function parseTfdt(data: Bytes, range: BoxRange): bigint {
  const header = fullBoxHeader(data, range);
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  if (header.version === 1) {
    if (header.dataStart + 8 !== range.end) throw new Error('fMP4 tfdt 不完整');
    return view.getBigUint64(header.dataStart);
  }
  if (header.version !== 0 || header.dataStart + 4 !== range.end) {
    throw new Error('fMP4 tfdt 版本或长度无效');
  }
  return BigInt(view.getUint32(header.dataStart));
}

function parseTrackRuns(
  data: Bytes,
  traf: BoxRange,
  moofStart: number,
  implicitBaseDataOffset: number,
  track: TrackTemplate,
  defaults: TrexDefaults | undefined,
  chunks: FlatChunk[],
): number {
  const parts = children(data, traf);
  const unsupported = new Set(['senc', 'saio', 'saiz', 'subs', 'sbgp', 'sgpd', 'uuid']);
  if (parts.some((part) => unsupported.has(part.type))) {
    throw new Error('暂不支持包含加密或辅助样本数据的 fMP4');
  }
  const tfhdRange = parts.filter((part) => part.type === 'tfhd');
  const truns = parts.filter((part) => part.type === 'trun');
  const tfdts = parts.filter((part) => part.type === 'tfdt');
  if (tfhdRange.length !== 1 || truns.length === 0 || tfdts.length > 1) {
    throw new Error('fMP4 traf 缺少必要且唯一的 tfhd/trun/tfdt');
  }
  const tfhd = parseTfhd(data, tfhdRange[0], defaults);
  if (tfhd.trackId !== track.id) {
    throw new Error('fMP4 tfhd 轨道编号不一致');
  }
  if (tfhd.defaultDescriptionIndex < 1
    || tfhd.defaultDescriptionIndex > track.sampleDescriptionCount) {
    throw new Error(`fMP4 轨道 ${track.id} 的样本描述索引无效`);
  }
  const decodeTime = tfdts.length === 1
    ? parseTfdt(data, tfdts[0])
    : (track.nextDecodeTime ?? BIGINT_ZERO);
  if (track.nextDecodeTime !== undefined && decodeTime !== track.nextDecodeTime) {
    throw new Error(`fMP4 轨道 ${track.id} 的片段时间线不连续`);
  }
  track.firstDecodeTime ??= decodeTime;
  let nextDecodeTime = decodeTime;
  let dataCursor: number | undefined;
  const baseDataOffset = tfhd.baseDataOffset
    ?? (tfhd.defaultBaseIsMoof ? moofStart : implicitBaseDataOffset);
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);

  truns.forEach((trun) => {
    const header = fullBoxHeader(data, trun);
    let offset = header.dataStart;
    if (offset + 4 > trun.end) throw new Error('fMP4 trun 不完整');
    const sampleCount = view.getUint32(offset);
    offset += 4;
    let runDataOffset: number | undefined;
    let firstSampleFlags: number | undefined;
    if ((header.flags & 0x000001) !== 0) {
      if (offset + 4 > trun.end) throw new Error('fMP4 trun data_offset 不完整');
      runDataOffset = view.getInt32(offset);
      offset += 4;
    }
    if ((header.flags & 0x000004) !== 0) {
      if (offset + 4 > trun.end) throw new Error('fMP4 trun first_sample_flags 不完整');
      firstSampleFlags = view.getUint32(offset);
      offset += 4;
    }
    const sourceStart = runDataOffset === undefined
      ? dataCursor
      : baseDataOffset + runDataOffset;
    if (sourceStart === undefined || !Number.isSafeInteger(sourceStart) || sourceStart < 0) {
      throw new Error('fMP4 trun 没有可安全解析的媒体数据偏移');
    }
    let runSize = 0;
    for (let sampleIndex = 0; sampleIndex < sampleCount; sampleIndex += 1) {
      let duration = tfhd.defaultDuration;
      let size = tfhd.defaultSize;
      let sampleFlags = sampleIndex === 0 && firstSampleFlags !== undefined
        ? firstSampleFlags
        : tfhd.defaultFlags;
      let compositionOffset = 0;
      if ((header.flags & 0x000100) !== 0) {
        if (offset + 4 > trun.end) throw new Error('fMP4 trun sample_duration 不完整');
        duration = view.getUint32(offset);
        offset += 4;
      }
      if ((header.flags & 0x000200) !== 0) {
        if (offset + 4 > trun.end) throw new Error('fMP4 trun sample_size 不完整');
        size = view.getUint32(offset);
        offset += 4;
      }
      if ((header.flags & 0x000400) !== 0) {
        if (offset + 4 > trun.end) throw new Error('fMP4 trun sample_flags 不完整');
        sampleFlags = view.getUint32(offset);
        offset += 4;
      }
      if ((header.flags & 0x000800) !== 0) {
        if (offset + 4 > trun.end) throw new Error('fMP4 trun composition offset 不完整');
        compositionOffset = header.version === 1
          ? view.getInt32(offset)
          : view.getUint32(offset);
        offset += 4;
      }
      if (duration === 0 || size === 0) {
        throw new Error(`fMP4 轨道 ${track.id} 包含零时长或零大小样本`);
      }
      track.samples.push({
        compositionOffset,
        duration,
        flags: sampleFlags,
        size,
      });
      runSize += size;
      if (!Number.isSafeInteger(runSize)) {
        throw new Error('fMP4 片段大小超出浏览器可安全处理的范围');
      }
      nextDecodeTime += BigInt(duration);
    }
    if (offset !== trun.end) {
      throw new Error('fMP4 trun 含有无法识别的数据');
    }
    if (sampleCount > 0) {
      const chunk: FlatChunk = {
        descriptionIndex: tfhd.defaultDescriptionIndex,
        outputOffset: 0,
        sampleCount,
        size: runSize,
        sourceStart,
        trackId: track.id,
      };
      track.chunks.push(chunk);
      chunks.push(chunk);
    }
    dataCursor = sourceStart + runSize;
  });
  track.nextDecodeTime = nextDecodeTime;
  return dataCursor ?? implicitBaseDataOffset;
}

function validateChunkSources(chunks: FlatChunk[], mdats: BoxRange[]): number {
  const ordered = [...chunks].sort((left, right) => left.sourceStart - right.sourceStart);
  let previousEnd = -1;
  let total = 0;
  ordered.forEach((chunk) => {
    const end = chunk.sourceStart + chunk.size;
    const containingMdat = mdats.some((mdat) => (
      chunk.sourceStart >= mdat.start + mdat.headerSize && end <= mdat.end
    ));
    if (!containingMdat) {
      throw new Error('fMP4 样本偏移没有落在 mdat 媒体区内');
    }
    if (chunk.sourceStart < previousEnd) {
      throw new Error('fMP4 样本数据范围互相重叠');
    }
    previousEnd = end;
    total += chunk.size;
    if (!Number.isSafeInteger(total)) {
      throw new Error('fMP4 媒体数据总量超出浏览器可安全处理的范围');
    }
  });
  return total;
}

function runLengthTable(values: number[]): number[] {
  const entries: number[] = [];
  values.forEach((value) => {
    const countIndex = entries.length - 2;
    if (entries.length >= 2 && entries[entries.length - 1] === value) {
      entries[countIndex] += 1;
    } else {
      entries.push(1, value);
    }
  });
  return entries;
}

function compositionTable(values: number[]): Bytes | undefined {
  if (values.every((value) => value === 0)) {
    return undefined;
  }
  const entries = runLengthTable(values);
  const signed = values.some((value) => value < 0);
  const payload = new Uint8Array(entries.length * 4);
  const view = new DataView(payload.buffer);
  entries.forEach((value, index) => {
    if (index % 2 === 0) {
      view.setUint32(index * 4, value);
    } else if (signed) {
      view.setInt32(index * 4, value);
    } else {
      view.setUint32(index * 4, value);
    }
  });
  return fullBox('ctts', signed ? 1 : 0, 0, uint32(entries.length / 2), payload);
}

function sampleToChunkTable(chunks: FlatChunk[]): number[] {
  const values: number[] = [];
  chunks.forEach((chunk, index) => {
    const previousCount = index === 0 ? -1 : chunks[index - 1].sampleCount;
    const previousDescription = index === 0 ? -1 : chunks[index - 1].descriptionIndex;
    if (chunk.sampleCount !== previousCount
      || chunk.descriptionIndex !== previousDescription) {
      values.push(index + 1, chunk.sampleCount, chunk.descriptionIndex);
    }
  });
  return values;
}

function buildSampleTable(track: TrackTemplate, useCo64: boolean): Bytes {
  if (track.samples.length === 0 || track.chunks.length === 0) {
    throw new Error(`fMP4 轨道 ${track.id} 没有可发布的样本`);
  }
  const chunkSampleCount = track.chunks.reduce((total, chunk) => total + chunk.sampleCount, 0);
  if (chunkSampleCount !== track.samples.length) {
    throw new Error(`fMP4 轨道 ${track.id} 的 chunk 与 sample 数量不一致`);
  }
  const sttsEntries = runLengthTable(track.samples.map((sample) => sample.duration));
  const stts = fullBox(
    'stts', 0, 0,
    uint32(sttsEntries.length / 2),
    uint32Table(sttsEntries),
  );
  const ctts = compositionTable(track.samples.map((sample) => sample.compositionOffset));
  const stscEntries = sampleToChunkTable(track.chunks);
  const stsc = fullBox(
    'stsc', 0, 0,
    uint32(stscEntries.length / 3),
    uint32Table(stscEntries),
  );
  const stsz = fullBox(
    'stsz', 0, 0,
    uint32(0),
    uint32(track.samples.length),
    uint32Table(track.samples.map((sample) => sample.size)),
  );
  const chunkOffsets = track.chunks.map((chunk) => chunk.outputOffset);
  const offsets = useCo64
    ? fullBox('co64', 0, 0, uint32(chunkOffsets.length), uint64Table(chunkOffsets))
    : fullBox('stco', 0, 0, uint32(chunkOffsets.length), uint32Table(chunkOffsets));
  const syncSamples = track.samples
    .map((sample, index) => ((sample.flags & 0x0001_0000) === 0 ? index + 1 : 0))
    .filter((index) => index !== 0);
  const stss = track.handlerType === 'vide' && syncSamples.length < track.samples.length
    ? fullBox('stss', 0, 0, uint32(syncSamples.length), uint32Table(syncSamples))
    : undefined;
  return box(
    'stbl',
    track.stsd,
    stts,
    ...(ctts ? [ctts] : []),
    stsc,
    stsz,
    offsets,
    ...(stss ? [stss] : []),
  );
}

function patchDuration(source: Bytes, type: 'mvhd' | 'tkhd' | 'mdhd', duration: bigint): Bytes {
  const result = source.slice();
  const root = parseBox(result, 0, result.byteLength);
  const header = fullBoxHeader(result, root);
  const view = new DataView(result.buffer, result.byteOffset, result.byteLength);
  const offset = type === 'tkhd'
    ? (header.version === 1 ? header.dataStart + 24 : header.dataStart + 16)
    : (header.version === 1 ? header.dataStart + 20 : header.dataStart + 12);
  if (header.version === 1) {
    if (offset + 8 > root.end) throw new Error(`fMP4 ${type} 不完整`);
    view.setBigUint64(offset, duration);
  } else if (header.version === 0) {
    if (duration > BigInt(UINT32_MAX)) {
      throw new Error(`fMP4 ${type} 时长需要 version 1，当前浏览器展平器无法安全升级`);
    }
    if (offset + 4 > root.end) throw new Error(`fMP4 ${type} 不完整`);
    view.setUint32(offset, Number(duration));
  } else {
    throw new Error(`fMP4 ${type} 版本不受支持`);
  }
  return result;
}

function editList(delayMovie: bigint, mediaDurationMovie: bigint): Bytes | undefined {
  if (delayMovie === BIGINT_ZERO) {
    return undefined;
  }
  const version = delayMovie > BigInt(UINT32_MAX)
    || mediaDurationMovie > BigInt(UINT32_MAX)
    ? 1
    : 0;
  const emptyEdit = version === 1
    ? concat(uint64(delayMovie), int64(BigInt(-1)), uint16(1), uint16(0))
    : concat(uint32(Number(delayMovie)), int32(-1), uint16(1), uint16(0));
  const mediaEdit = version === 1
    ? concat(uint64(mediaDurationMovie), int64(BIGINT_ZERO), uint16(1), uint16(0))
    : concat(uint32(Number(mediaDurationMovie)), int32(0), uint16(1), uint16(0));
  return box('edts', fullBox('elst', version, 0, uint32(2), emptyEdit, mediaEdit));
}

function rewriteContainer(
  source: Bytes,
  root: BoxRange,
  transform: (child: BoxRange) => Uint8Array | Uint8Array[] | undefined,
): Bytes {
  const parts: Uint8Array[] = [];
  children(source, root).forEach((child) => {
    const replacement = transform(child);
    if (replacement === undefined) {
      return;
    }
    if (Array.isArray(replacement)) {
      parts.push(...replacement);
    } else {
      parts.push(replacement);
    }
  });
  return box(root.type, ...parts);
}

function rebuildTrack(
  track: TrackTemplate,
  timing: TrackTiming,
  useCo64: boolean,
): Bytes {
  const source = track.original;
  const root = parseBox(source, 0, source.byteLength);
  const newStbl = buildSampleTable(track, useCo64);
  const edit = editList(timing.delayMovie, timing.movieDuration);
  return rewriteContainer(source, root, (trakChild) => {
    if (trakChild.type === 'edts') {
      return undefined;
    }
    if (trakChild.type === 'tkhd') {
      const tkhd = patchDuration(sliceBox(source, trakChild), 'tkhd', timing.delayMovie + timing.movieDuration);
      return edit ? [tkhd, edit] : tkhd;
    }
    if (trakChild.type !== 'mdia') {
      return sliceBox(source, trakChild);
    }
    return rewriteContainer(source, trakChild, (mdiaChild) => {
      if (mdiaChild.type === 'mdhd') {
        return patchDuration(sliceBox(source, mdiaChild), 'mdhd', timing.mediaDuration);
      }
      if (mdiaChild.type !== 'minf') {
        return sliceBox(source, mdiaChild);
      }
      return rewriteContainer(source, mdiaChild, (minfChild) => (
        minfChild.type === 'stbl' ? newStbl : sliceBox(source, minfChild)
      ));
    });
  });
}

function scaleDuration(value: bigint, fromTimescale: number, toTimescale: number): bigint {
  return (value * BigInt(toTimescale) + BigInt(Math.floor(fromTimescale / 2)))
    / BigInt(fromTimescale);
}

function buildTimings(
  tracks: TrackTemplate[],
  movieTimescale: number,
): { movieDuration: bigint; timings: Map<number, TrackTiming> } {
  const starts = tracks.map((track) => {
    if (track.firstDecodeTime === undefined || track.nextDecodeTime === undefined) {
      throw new Error(`fMP4 轨道 ${track.id} 没有完整时间线`);
    }
    return scaleDuration(track.firstDecodeTime, track.mediaTimescale, movieTimescale);
  });
  const globalStart = starts.reduce((minimum, value) => value < minimum ? value : minimum);
  const timings = new Map<number, TrackTiming>();
  let movieDuration = BIGINT_ZERO;
  tracks.forEach((track, index) => {
    const first = track.firstDecodeTime!;
    const next = track.nextDecodeTime!;
    const mediaDuration = next - first;
    const scaledDuration = scaleDuration(mediaDuration, track.mediaTimescale, movieTimescale);
    const delayMovie = starts[index] - globalStart;
    const total = delayMovie + scaledDuration;
    if (total > movieDuration) movieDuration = total;
    timings.set(track.id, {
      delayMovie,
      mediaDuration,
      movieDuration: scaledDuration,
    });
  });
  return { movieDuration, timings };
}

function rebuildMoov(
  moov: Bytes,
  tracks: TrackTemplate[],
  timings: Map<number, TrackTiming>,
  movieDuration: bigint,
  useCo64: boolean,
): Bytes {
  const root = parseBox(moov, 0, moov.byteLength);
  let trackIndex = 0;
  return rewriteContainer(moov, root, (child) => {
    if (child.type === 'mvex') {
      return undefined;
    }
    if (child.type === 'mvhd') {
      return patchDuration(sliceBox(moov, child), 'mvhd', movieDuration);
    }
    if (child.type === 'trak') {
      const track = tracks[trackIndex];
      trackIndex += 1;
      const timing = timings.get(track.id);
      if (!timing) throw new Error(`fMP4 轨道 ${track.id} 缺少时长`);
      return rebuildTrack(track, timing, useCo64);
    }
    if (child.type === 'pssh') {
      throw new Error('暂不支持在浏览器中展平加密 fMP4');
    }
    return sliceBox(moov, child);
  });
}

function mdatHeader(payloadSize: number): Bytes {
  if (payloadSize + 8 <= UINT32_MAX) {
    return concat(uint32(payloadSize + 8), ascii('mdat'));
  }
  return concat(uint32(1), ascii('mdat'), uint64(BigInt(payloadSize) + BigInt(16)));
}

function assignChunkOffsets(chunks: FlatChunk[], firstPayloadOffset: number): void {
  let offset = firstPayloadOffset;
  chunks.forEach((chunk) => {
    chunk.outputOffset = offset;
    offset += chunk.size;
    if (!Number.isSafeInteger(offset)) {
      throw new Error('普通 MP4 输出偏移超出浏览器可安全处理的范围');
    }
  });
}

export async function flattenFragmentedMp4(
  file: File,
  onProgress?: FragmentFlattenProgress,
): Promise<File> {
  const top = await topLevelBoxes(file, onProgress);
  const ftyps = top.filter((entry) => entry.type === 'ftyp');
  const moovs = top.filter((entry) => entry.type === 'moov');
  const moofs = top.filter((entry) => entry.type === 'moof');
  const mdats = top.filter((entry) => entry.type === 'mdat');
  if (top.some((entry) => entry.type === 'pssh')) {
    throw new Error('暂不支持在浏览器中展平加密 fMP4');
  }
  if (ftyps.length !== 1 || moovs.length !== 1 || moofs.length === 0 || mdats.length === 0) {
    throw new Error('文件不是可安全展平的 fMP4');
  }
  const ftyp = ftyps[0];
  const moovRange = moovs[0];
  if (moovRange.size > MAX_MOOV_SIZE) {
    throw new Error('fMP4 moov 元数据异常过大，已停止浏览器处理');
  }
  const moov = new Uint8Array(await file.slice(moovRange.start, moovRange.end).arrayBuffer());
  const moovRoot = parseBox(moov, 0, moov.byteLength);
  const moovChildren = children(moov, moovRoot);
  const mvhd = moovChildren.filter((child) => child.type === 'mvhd');
  const mvex = moovChildren.filter((child) => child.type === 'mvex');
  const trakRanges = moovChildren.filter((child) => child.type === 'trak');
  if (mvhd.length !== 1 || mvex.length !== 1 || trakRanges.length === 0) {
    throw new Error('fMP4 moov 缺少唯一的 mvhd/mvex 或没有轨道');
  }
  const movieTimescale = parseMovieTimescale(moov, mvhd[0]);
  const trex = parseTrexDefaults(moov, mvex[0]);
  const tracks = trakRanges.map((trak) => parseTrackTemplate(moov, trak));
  const tracksById = new Map(tracks.map((track) => [track.id, track]));
  if (tracksById.size !== tracks.length) {
    throw new Error('fMP4 包含重复轨道编号');
  }
  const chunks: FlatChunk[] = [];

  for (let index = 0; index < moofs.length; index += 1) {
    const moofRange = moofs[index];
    if (moofRange.size > MAX_MOOF_SIZE) {
      throw new Error('fMP4 moof 元数据异常过大，已停止浏览器处理');
    }
    const data = new Uint8Array(await file.slice(moofRange.start, moofRange.end).arrayBuffer());
    const root = parseBox(data, 0, data.byteLength);
    const trafs = children(data, root).filter((child) => child.type === 'traf');
    if (trafs.length === 0) {
      throw new Error('fMP4 moof 中没有 traf');
    }
    let implicitBaseDataOffset = moofRange.start;
    trafs.forEach((traf) => {
      const tfhdRange = requiredChild(data, traf, 'tfhd');
      const tfhdHeader = fullBoxHeader(data, tfhdRange);
      const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
      if (tfhdHeader.dataStart + 4 > tfhdRange.end) throw new Error('fMP4 tfhd 不完整');
      const trackId = view.getUint32(tfhdHeader.dataStart);
      const track = tracksById.get(trackId);
      if (!track) throw new Error(`fMP4 片段引用了未知轨道 ${trackId}`);
      implicitBaseDataOffset = parseTrackRuns(
        data,
        traf,
        moofRange.start,
        implicitBaseDataOffset,
        track,
        trex.get(trackId),
        chunks,
      );
    });
    onProgress?.(15 + Math.round(((index + 1) / moofs.length) * 55));
  }

  if (tracks.some((track) => track.samples.length === 0)) {
    throw new Error('fMP4 存在没有媒体样本的轨道，无法安全展平');
  }
  const payloadSize = validateChunkSources(chunks, mdats);
  const { movieDuration, timings } = buildTimings(tracks, movieTimescale);
  const ftypBytes = new Uint8Array(await file.slice(ftyp.start, ftyp.end).arrayBuffer());
  const mediaHeader = mdatHeader(payloadSize);
  let useCo64 = false;
  assignChunkOffsets(chunks, 0);
  let flatMoov = rebuildMoov(moov, tracks, timings, movieDuration, useCo64);
  let firstPayloadOffset = ftypBytes.byteLength + flatMoov.byteLength + mediaHeader.byteLength;
  assignChunkOffsets(chunks, firstPayloadOffset);
  if (chunks.some((chunk) => chunk.outputOffset > UINT32_MAX)) {
    useCo64 = true;
    assignChunkOffsets(chunks, 0);
    flatMoov = rebuildMoov(moov, tracks, timings, movieDuration, useCo64);
    firstPayloadOffset = ftypBytes.byteLength + flatMoov.byteLength + mediaHeader.byteLength;
    assignChunkOffsets(chunks, firstPayloadOffset);
  }
  flatMoov = rebuildMoov(moov, tracks, timings, movieDuration, useCo64);

  onProgress?.(85);
  const output = new File(
    [
      ftypBytes,
      flatMoov,
      mediaHeader,
      ...chunks.map((chunk) => file.slice(chunk.sourceStart, chunk.sourceStart + chunk.size)),
    ],
    file.name,
    { type: file.type || 'video/mp4', lastModified: file.lastModified },
  );
  const expectedSize = ftypBytes.byteLength + flatMoov.byteLength + mediaHeader.byteLength + payloadSize;
  if (output.size !== expectedSize) {
    throw new Error('fMP4 展平后的普通 MP4 文件大小不一致');
  }
  onProgress?.(100);
  return output;
}
