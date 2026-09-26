const ADTS_SAMPLE_RATES = [
  96_000,
  88_200,
  64_000,
  48_000,
  44_100,
  32_000,
  24_000,
  22_050,
  16_000,
  12_000,
  11_025,
  8_000,
  7_350,
] as const;

export interface PreviewDurationInput {
  audioExpected: boolean;
  audioRequiresProbe: boolean;
  browserAudioDuration?: number;
  probedAudioDuration?: number;
  videoDuration?: number;
}

function playableDuration(value: number | undefined): number | undefined {
  return value !== undefined && Number.isFinite(value) && value > 0
    ? value
    : undefined;
}

export function resolvePreviewDuration({
  audioExpected,
  audioRequiresProbe,
  browserAudioDuration,
  probedAudioDuration,
  videoDuration,
}: PreviewDurationInput): number {
  if (audioExpected) {
    if (audioRequiresProbe) {
      return playableDuration(probedAudioDuration) ?? 0;
    }
    return playableDuration(browserAudioDuration) ?? 0;
  }
  return playableDuration(videoDuration) ?? 0;
}

export function isAdtsAudio(mimeType?: string, uri?: string): boolean {
  const normalizedMimeType = mimeType?.toLowerCase().split(';', 1)[0].trim();
  if (
    normalizedMimeType === 'audio/aac'
    || normalizedMimeType === 'audio/aacp'
    || normalizedMimeType === 'audio/x-aac'
    || normalizedMimeType === 'audio/vnd.dlna.adts'
  ) {
    return true;
  }
  return uri?.split(/[?#]/, 1)[0].toLowerCase().endsWith('.aac') ?? false;
}

export function isExpectedPlaybackInterruption(
  error: unknown,
  requestId: number,
  currentRequestId: number,
): boolean {
  const errorName = typeof error === 'object'
    && error !== null
    && 'name' in error
    && typeof error.name === 'string'
    ? error.name
    : undefined;
  return requestId !== currentRequestId || errorName === 'AbortError';
}

function isAdtsHeader(bytes: Uint8Array, offset: number): boolean {
  return offset + 7 <= bytes.length
    && bytes[offset] === 0xff
    && (bytes[offset + 1] & 0xf6) === 0xf0;
}

function skipLeadingId3Tags(bytes: Uint8Array): number {
  let offset = 0;
  while (
    offset + 10 <= bytes.length
    && bytes[offset] === 0x49
    && bytes[offset + 1] === 0x44
    && bytes[offset + 2] === 0x33
  ) {
    const sizeBytes = bytes.subarray(offset + 6, offset + 10);
    if (sizeBytes.some((value) => (value & 0x80) !== 0)) {
      throw new Error('AAC 文件包含无效的 ID3 标签');
    }
    const payloadSize = (sizeBytes[0] << 21)
      | (sizeBytes[1] << 14)
      | (sizeBytes[2] << 7)
      | sizeBytes[3];
    const footerSize = (bytes[offset + 5] & 0x10) === 0x10 ? 10 : 0;
    const nextOffset = offset + 10 + payloadSize + footerSize;
    if (nextOffset > bytes.length) {
      throw new Error('AAC 文件包含不完整的 ID3 标签');
    }
    offset = nextOffset;
  }
  return offset;
}

export function parseAdtsDuration(source: ArrayBuffer | Uint8Array): number {
  const bytes = source instanceof Uint8Array ? source : new Uint8Array(source);
  let offset = skipLeadingId3Tags(bytes);
  let frameCount = 0;
  let duration = 0;

  while (offset + 7 <= bytes.length) {
    if (!isAdtsHeader(bytes, offset)) {
      offset += 1;
      continue;
    }

    const protectionAbsent = (bytes[offset + 1] & 0x01) === 1;
    const headerLength = protectionAbsent ? 7 : 9;
    const sampleRateIndex = (bytes[offset + 2] & 0x3c) >> 2;
    const sampleRate = ADTS_SAMPLE_RATES[sampleRateIndex];
    const frameLength = ((bytes[offset + 3] & 0x03) << 11)
      | (bytes[offset + 4] << 3)
      | ((bytes[offset + 5] & 0xe0) >> 5);

    if (
      sampleRate === undefined
      || frameLength < headerLength
      || offset + frameLength > bytes.length
    ) {
      offset += 1;
      continue;
    }

    const rawDataBlockCount = bytes[offset + 6] & 0x03;
    duration += (1_024 * (rawDataBlockCount + 1)) / sampleRate;
    frameCount += 1;
    offset += frameLength;
  }

  if (frameCount === 0 || !Number.isFinite(duration) || duration <= 0) {
    throw new Error('AAC 文件中没有可识别的 ADTS 音频帧');
  }
  return duration;
}
