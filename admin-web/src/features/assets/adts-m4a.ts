const UINT32_MAX = 0xffff_ffff;
const ADTS_READ_CHUNK_SIZE = 4 * 1024 * 1024;
const MP4_SAMPLES_PER_CHUNK = 32;
const BLOB_PART_SAMPLE_LIMIT = 512;
const BLOB_PART_SIZE_LIMIT = 4 * 1024 * 1024;
const AAC_SAMPLE_DURATION = 1024;
const BIGINT_ZERO = BigInt(0);
const UINT64_MAX = BigInt('18446744073709551615');

const SAMPLE_RATES = [
  96000, 88200, 64000, 48000, 44100, 32000, 24000,
  22050, 16000, 12000, 11025, 8000, 7350,
] as const;

type Bytes = Uint8Array<ArrayBuffer>;

interface AdtsConfiguration {
  audioObjectType: number;
  channelConfiguration: number;
  sampleRate: number;
  samplingFrequencyIndex: number;
}

interface AdtsFrameHeader extends AdtsConfiguration {
  frameLength: number;
  headerLength: number;
}

interface AdtsScanResult extends AdtsConfiguration {
  chunkRelativeOffsets: number[];
  maxSampleSize: number;
  payloadParts: Blob[];
  payloadSize: number;
  sampleSizes: number[];
}

export type AdtsPreparationProgress = (percent: number) => void;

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
    throw new Error('M4A uint16 数值超出范围');
  }
  const result = new Uint8Array(2);
  new DataView(result.buffer).setUint16(0, value);
  return result;
}

function uint24(value: number): Bytes {
  if (!Number.isInteger(value) || value < 0 || value > 0xff_ffff) {
    throw new Error('M4A uint24 数值超出范围');
  }
  return bytes((value >>> 16) & 0xff, (value >>> 8) & 0xff, value & 0xff);
}

function uint32(value: number): Bytes {
  if (!Number.isInteger(value) || value < 0 || value > UINT32_MAX) {
    throw new Error('M4A uint32 数值超出范围');
  }
  const result = new Uint8Array(4);
  new DataView(result.buffer).setUint32(0, value);
  return result;
}

function uint64(value: bigint): Bytes {
  if (value < BIGINT_ZERO || value > UINT64_MAX) {
    throw new Error('M4A uint64 数值超出范围');
  }
  const result = new Uint8Array(8);
  new DataView(result.buffer).setBigUint64(0, value);
  return result;
}

function uint32Table(values: number[]): Bytes {
  const result = new Uint8Array(values.length * 4);
  const view = new DataView(result.buffer);
  values.forEach((value, index) => {
    if (!Number.isInteger(value) || value < 0 || value > UINT32_MAX) {
      throw new Error('M4A 表格数值超出 uint32 范围');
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
      throw new Error('M4A 偏移超出浏览器可安全处理的范围');
    }
    view.setBigUint64(index * 8, BigInt(value));
  });
  return result;
}

function box(type: string, ...parts: Uint8Array[]): Bytes {
  const payloadSize = parts.reduce((total, part) => total + part.byteLength, 0);
  const size = 8 + payloadSize;
  if (type.length !== 4 || size > UINT32_MAX) {
    throw new Error(`M4A ${type} box 大小无效`);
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

function descriptorLength(length: number): Bytes {
  if (!Number.isInteger(length) || length < 0 || length > 0x0fff_ffff) {
    throw new Error('M4A descriptor 长度无效');
  }
  const encoded = [length & 0x7f];
  let remaining = length >>> 7;
  while (remaining > 0) {
    encoded.unshift((remaining & 0x7f) | 0x80);
    remaining >>>= 7;
  }
  return new Uint8Array(encoded);
}

function descriptor(tag: number, payload: Bytes): Bytes {
  return concat(bytes(tag), descriptorLength(payload.byteLength), payload);
}

function audioSpecificConfig(configuration: AdtsConfiguration): Bytes {
  const { audioObjectType, channelConfiguration, samplingFrequencyIndex } = configuration;
  return bytes(
    (audioObjectType << 3) | (samplingFrequencyIndex >>> 1),
    ((samplingFrequencyIndex & 1) << 7) | (channelConfiguration << 3),
  );
}

function esds(
  configuration: AdtsConfiguration,
  maxSampleSize: number,
  averageBitrate: number,
  maximumBitrate: number,
): Bytes {
  const decoderSpecific = descriptor(0x05, audioSpecificConfig(configuration));
  const decoderConfig = descriptor(0x04, concat(
    bytes(0x40, 0x15),
    uint24(Math.min(maxSampleSize, 0xff_ffff)),
    uint32(Math.min(maximumBitrate, UINT32_MAX)),
    uint32(Math.min(averageBitrate, UINT32_MAX)),
    decoderSpecific,
  ));
  const slConfig = descriptor(0x06, bytes(0x02));
  const esDescriptor = descriptor(0x03, concat(
    uint16(1),
    bytes(0),
    decoderConfig,
    slConfig,
  ));
  return fullBox('esds', 0, 0, esDescriptor);
}

const identityMatrix = () => uint32Table([
  0x0001_0000, 0, 0,
  0, 0x0001_0000, 0,
  0, 0, 0x4000_0000,
]);

function movieHeader(duration: bigint): Bytes {
  const common = [
    uint32(0x0001_0000),
    uint16(0x0100),
    uint16(0),
    uint32(0),
    uint32(0),
    identityMatrix(),
    new Uint8Array(24),
    uint32(2),
  ];
  if (duration <= BigInt(UINT32_MAX)) {
    return fullBox(
      'mvhd', 0, 0,
      uint32(0), uint32(0), uint32(1000), uint32(Number(duration)),
      ...common,
    );
  }
  return fullBox(
    'mvhd', 1, 0,
    uint64(BIGINT_ZERO), uint64(BIGINT_ZERO), uint32(1000), uint64(duration),
    ...common,
  );
}

function trackHeader(duration: bigint): Bytes {
  const common = [
    uint32(0),
    uint32(0),
    uint16(0),
    uint16(0),
    uint16(0x0100),
    uint16(0),
    identityMatrix(),
    uint32(0),
    uint32(0),
  ];
  if (duration <= BigInt(UINT32_MAX)) {
    return fullBox(
      'tkhd', 0, 0x000007,
      uint32(0), uint32(0), uint32(1), uint32(0), uint32(Number(duration)),
      ...common,
    );
  }
  return fullBox(
    'tkhd', 1, 0x000007,
    uint64(BIGINT_ZERO), uint64(BIGINT_ZERO), uint32(1), uint32(0), uint64(duration),
    ...common,
  );
}

function mediaHeader(sampleRate: number, duration: bigint): Bytes {
  const languageUnd = (21 << 10) | (14 << 5) | 4;
  if (duration <= BigInt(UINT32_MAX)) {
    return fullBox(
      'mdhd', 0, 0,
      uint32(0), uint32(0), uint32(sampleRate), uint32(Number(duration)),
      uint16(languageUnd), uint16(0),
    );
  }
  return fullBox(
    'mdhd', 1, 0,
    uint64(BIGINT_ZERO), uint64(BIGINT_ZERO), uint32(sampleRate), uint64(duration),
    uint16(languageUnd), uint16(0),
  );
}

function handler(): Bytes {
  return fullBox(
    'hdlr', 0, 0,
    uint32(0), ascii('soun'), uint32(0), uint32(0), uint32(0),
    concat(ascii('SoundHandler'), bytes(0)),
  );
}

function sampleEntry(
  configuration: AdtsConfiguration,
  maxSampleSize: number,
  averageBitrate: number,
  maximumBitrate: number,
): Bytes {
  const channels = [0, 1, 2, 3, 4, 5, 6, 8][configuration.channelConfiguration];
  const fixedSampleRate = configuration.sampleRate <= 0xffff
    ? configuration.sampleRate * 0x1_0000
    : 0;
  return box(
    'mp4a',
    new Uint8Array(6),
    uint16(1),
    uint32(0),
    uint32(0),
    uint16(channels),
    uint16(16),
    uint16(0),
    uint16(0),
    uint32(fixedSampleRate),
    esds(configuration, maxSampleSize, averageBitrate, maximumBitrate),
  );
}

function sampleToChunkEntries(sampleCount: number): number[] {
  const chunkCount = Math.ceil(sampleCount / MP4_SAMPLES_PER_CHUNK);
  const values: number[] = [];
  let previousSamplesPerChunk = -1;
  for (let chunk = 0; chunk < chunkCount; chunk += 1) {
    const samplesPerChunk = Math.min(
      MP4_SAMPLES_PER_CHUNK,
      sampleCount - chunk * MP4_SAMPLES_PER_CHUNK,
    );
    if (samplesPerChunk !== previousSamplesPerChunk) {
      values.push(chunk + 1, samplesPerChunk, 1);
      previousSamplesPerChunk = samplesPerChunk;
    }
  }
  return values;
}

function sampleTable(
  scan: AdtsScanResult,
  chunkOffsets: number[],
  useCo64: boolean,
  averageBitrate: number,
  maximumBitrate: number,
): Bytes {
  const entry = sampleEntry(scan, scan.maxSampleSize, averageBitrate, maximumBitrate);
  const stsd = fullBox('stsd', 0, 0, uint32(1), entry);
  const stts = fullBox(
    'stts', 0, 0,
    uint32(1), uint32(scan.sampleSizes.length), uint32(AAC_SAMPLE_DURATION),
  );
  const stscEntries = sampleToChunkEntries(scan.sampleSizes.length);
  const stsc = fullBox(
    'stsc', 0, 0,
    uint32(stscEntries.length / 3),
    uint32Table(stscEntries),
  );
  const stsz = fullBox(
    'stsz', 0, 0,
    uint32(0), uint32(scan.sampleSizes.length), uint32Table(scan.sampleSizes),
  );
  const offsets = useCo64
    ? fullBox('co64', 0, 0, uint32(chunkOffsets.length), uint64Table(chunkOffsets))
    : fullBox('stco', 0, 0, uint32(chunkOffsets.length), uint32Table(chunkOffsets));
  return box('stbl', stsd, stts, stsc, stsz, offsets);
}

function buildMoov(
  scan: AdtsScanResult,
  chunkOffsets: number[],
  useCo64: boolean,
): Bytes {
  const mediaDuration = BigInt(scan.sampleSizes.length) * BigInt(AAC_SAMPLE_DURATION);
  const movieDuration = (mediaDuration * BigInt(1000) + BigInt(Math.floor(scan.sampleRate / 2)))
    / BigInt(scan.sampleRate);
  const averageBitrate = Math.round(
    (scan.payloadSize * 8 * scan.sampleRate) / Number(mediaDuration),
  );
  const maximumBitrate = Math.round(
    (scan.maxSampleSize * 8 * scan.sampleRate) / AAC_SAMPLE_DURATION,
  );
  const table = sampleTable(
    scan,
    chunkOffsets,
    useCo64,
    averageBitrate,
    Math.max(averageBitrate, maximumBitrate),
  );
  const dataReference = fullBox(
    'dref', 0, 0,
    uint32(1),
    fullBox('url ', 0, 1),
  );
  const mediaInformation = box(
    'minf',
    fullBox('smhd', 0, 0, uint16(0), uint16(0)),
    box('dinf', dataReference),
    table,
  );
  const media = box(
    'mdia',
    mediaHeader(scan.sampleRate, mediaDuration),
    handler(),
    mediaInformation,
  );
  return box(
    'moov',
    movieHeader(movieDuration),
    box('trak', trackHeader(movieDuration), media),
  );
}

function fileTypeBox(): Bytes {
  return box(
    'ftyp',
    ascii('M4A '),
    uint32(0x200),
    ascii('M4A '),
    ascii('isom'),
    ascii('iso2'),
    ascii('mp41'),
  );
}

function mdatHeader(payloadSize: number): Bytes {
  if (payloadSize + 8 <= UINT32_MAX) {
    return concat(uint32(payloadSize + 8), ascii('mdat'));
  }
  return concat(uint32(1), ascii('mdat'), uint64(BigInt(payloadSize) + BigInt(16)));
}

function parseAdtsFrame(bytesToParse: Uint8Array, offset: number): AdtsFrameHeader {
  const first = bytesToParse[offset];
  const second = bytesToParse[offset + 1];
  if (first !== 0xff || (second & 0xf0) !== 0xf0 || (second & 0x06) !== 0) {
    throw new Error('AAC 文件包含无效的 ADTS 同步头');
  }
  const profile = (bytesToParse[offset + 2] & 0xc0) >>> 6;
  const samplingFrequencyIndex = (bytesToParse[offset + 2] & 0x3c) >>> 2;
  const sampleRate = SAMPLE_RATES[samplingFrequencyIndex];
  if (!sampleRate) {
    throw new Error('AAC 文件使用了不支持的 ADTS 采样率索引');
  }
  const channelConfiguration = ((bytesToParse[offset + 2] & 1) << 2)
    | ((bytesToParse[offset + 3] & 0xc0) >>> 6);
  if (channelConfiguration === 0) {
    throw new Error('AAC ADTS 使用了程序配置声道，无法无损封装为 M4A');
  }
  const frameLength = ((bytesToParse[offset + 3] & 3) << 11)
    | (bytesToParse[offset + 4] << 3)
    | ((bytesToParse[offset + 5] & 0xe0) >>> 5);
  const headerLength = (second & 1) === 1 ? 7 : 9;
  if (frameLength <= headerLength) {
    throw new Error('AAC ADTS 帧长度无效');
  }
  if ((bytesToParse[offset + 6] & 3) !== 0) {
    throw new Error('AAC ADTS 单帧包含多个原始数据块，暂不支持直接封装');
  }
  return {
    audioObjectType: profile + 1,
    channelConfiguration,
    frameLength,
    headerLength,
    sampleRate,
    samplingFrequencyIndex,
  };
}

function sameConfiguration(
  expected: AdtsConfiguration,
  actual: AdtsConfiguration,
): boolean {
  return expected.audioObjectType === actual.audioObjectType
    && expected.channelConfiguration === actual.channelConfiguration
    && expected.sampleRate === actual.sampleRate
    && expected.samplingFrequencyIndex === actual.samplingFrequencyIndex;
}

async function adtsStart(file: File): Promise<number> {
  const header = new Uint8Array(await file.slice(0, Math.min(10, file.size)).arrayBuffer());
  if (header.byteLength < 3
    || header[0] !== 0x49
    || header[1] !== 0x44
    || header[2] !== 0x33) {
    return 0;
  }
  if (header.byteLength < 10 || header.slice(6, 10).some((value) => value > 0x7f)) {
    throw new Error('AAC 文件的 ID3v2 头不完整');
  }
  const tagSize = (header[6] << 21) | (header[7] << 14) | (header[8] << 7) | header[9];
  const footerSize = (header[5] & 0x10) !== 0 ? 10 : 0;
  const start = 10 + tagSize + footerSize;
  if (start >= file.size) {
    throw new Error('AAC 文件只有 ID3 标签，没有 ADTS 音频帧');
  }
  return start;
}

async function scanAdts(
  file: File,
  onProgress?: AdtsPreparationProgress,
): Promise<AdtsScanResult> {
  const start = await adtsStart(file);
  let readOffset = start;
  let bufferStart = start;
  let buffered = new Uint8Array(0);
  let configuration: AdtsConfiguration | undefined;
  const sampleSizes: number[] = [];
  const chunkRelativeOffsets: number[] = [];
  const payloadParts: Blob[] = [];
  let payloadGroup: Blob[] = [];
  let payloadGroupSize = 0;
  let payloadSize = 0;
  let maxSampleSize = 0;

  const flushPayloadGroup = () => {
    if (payloadGroup.length === 0) {
      return;
    }
    payloadParts.push(new Blob(payloadGroup));
    payloadGroup = [];
    payloadGroupSize = 0;
  };

  while (readOffset < file.size || buffered.byteLength > 0) {
    if (readOffset < file.size) {
      const end = Math.min(file.size, readOffset + ADTS_READ_CHUNK_SIZE);
      const next = new Uint8Array(await file.slice(readOffset, end).arrayBuffer());
      const combined = new Uint8Array(buffered.byteLength + next.byteLength);
      combined.set(buffered);
      combined.set(next, buffered.byteLength);
      buffered = combined;
      readOffset = end;
    }

    let cursor = 0;
    while (buffered.byteLength - cursor >= 7) {
      const header = parseAdtsFrame(buffered, cursor);
      if (buffered.byteLength - cursor < header.frameLength) {
        break;
      }
      if (!configuration) {
        configuration = header;
      } else if (!sameConfiguration(configuration, header)) {
        throw new Error('AAC ADTS 帧之间的编码配置不一致，无法直接封装');
      }
      const absoluteFrameStart = bufferStart + cursor;
      const sampleSize = header.frameLength - header.headerLength;
      if (sampleSizes.length % MP4_SAMPLES_PER_CHUNK === 0) {
        chunkRelativeOffsets.push(payloadSize);
      }
      const payload = file.slice(
        absoluteFrameStart + header.headerLength,
        absoluteFrameStart + header.frameLength,
      );
      payloadGroup.push(payload);
      payloadGroupSize += sampleSize;
      if (payloadGroup.length >= BLOB_PART_SAMPLE_LIMIT
        || payloadGroupSize >= BLOB_PART_SIZE_LIMIT) {
        flushPayloadGroup();
      }
      sampleSizes.push(sampleSize);
      payloadSize += sampleSize;
      maxSampleSize = Math.max(maxSampleSize, sampleSize);
      cursor += header.frameLength;
    }

    if (cursor > 0) {
      buffered = buffered.slice(cursor);
      bufferStart += cursor;
    }
    const denominator = Math.max(1, file.size - start);
    onProgress?.(Math.min(95, Math.round(((bufferStart - start) / denominator) * 95)));

    if (readOffset >= file.size) {
      if (buffered.byteLength > 0) {
        throw new Error('AAC ADTS 文件末尾存在截断帧或额外数据');
      }
      break;
    }
  }

  flushPayloadGroup();
  if (!configuration || sampleSizes.length === 0 || payloadSize === 0) {
    throw new Error('AAC 文件中没有可封装的 ADTS 音频帧');
  }
  return {
    ...configuration,
    chunkRelativeOffsets,
    maxSampleSize,
    payloadParts,
    payloadSize,
    sampleSizes,
  };
}

function isAacFilename(file: File): boolean {
  return file.name.toLowerCase().endsWith('.aac');
}

export async function prepareAdtsAacAsM4a(
  file: File,
  onProgress?: AdtsPreparationProgress,
): Promise<File> {
  if (!isAacFilename(file)) {
    return file;
  }
  if (file.size === 0) {
    throw new Error('AAC 文件为空');
  }

  const scan = await scanAdts(file, onProgress);
  const ftyp = fileTypeBox();
  const mdat = mdatHeader(scan.payloadSize);
  let useCo64 = false;
  let moov = buildMoov(
    scan,
    scan.chunkRelativeOffsets.map(() => 0),
    useCo64,
  );
  let firstPayloadOffset = ftyp.byteLength + moov.byteLength + mdat.byteLength;
  let chunkOffsets = scan.chunkRelativeOffsets.map((offset) => firstPayloadOffset + offset);
  if (chunkOffsets.some((offset) => offset > UINT32_MAX)) {
    useCo64 = true;
    moov = buildMoov(
      scan,
      scan.chunkRelativeOffsets.map(() => 0),
      useCo64,
    );
    firstPayloadOffset = ftyp.byteLength + moov.byteLength + mdat.byteLength;
    chunkOffsets = scan.chunkRelativeOffsets.map((offset) => firstPayloadOffset + offset);
  }
  moov = buildMoov(scan, chunkOffsets, useCo64);

  const name = file.name.replace(/\.aac$/i, '.m4a');
  const output = new File(
    [ftyp, moov, mdat, ...scan.payloadParts],
    name,
    { type: 'audio/mp4', lastModified: file.lastModified },
  );
  const expectedSize = ftyp.byteLength + moov.byteLength + mdat.byteLength + scan.payloadSize;
  if (output.size !== expectedSize) {
    throw new Error('AAC 封装后的 M4A 文件大小不一致');
  }
  onProgress?.(100);
  return output;
}
