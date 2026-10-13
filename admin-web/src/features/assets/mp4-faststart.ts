import { flattenFragmentedMp4 } from './fmp4-flatten';

const UINT32_MAX = 0xffff_ffff;
const MAX_MOOV_SIZE = 256 * 1024 * 1024;

interface BoxRange {
  type: string;
  start: number;
  size: number;
  headerSize: number;
  end: number;
}

interface MoovPatchResult {
  fragmented: boolean;
  patchedOffsets: number;
}

export type MediaPreparationProgress = (percent: number) => void;

function boxType(bytes: Uint8Array, offset: number): string {
  return String.fromCharCode(
    bytes[offset],
    bytes[offset + 1],
    bytes[offset + 2],
    bytes[offset + 3],
  );
}

function uint64(view: DataView, offset: number): number {
  const value = view.getBigUint64(offset);
  if (value > BigInt(Number.MAX_SAFE_INTEGER)) {
    throw new Error('MP4 box 大小超出浏览器可安全处理的范围');
  }
  return Number(value);
}

function parseBoxHeader(
  bytes: Uint8Array,
  start: number,
  containerEnd: number,
): BoxRange {
  if (containerEnd - start < 8) {
    throw new Error('MP4 box 头不完整');
  }
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const size32 = view.getUint32(start);
  const type = boxType(bytes, start + 4);
  let headerSize = 8;
  let size = size32;
  if (size32 === 1) {
    if (containerEnd - start < 16) {
      throw new Error(`MP4 ${type} 扩展 box 头不完整`);
    }
    headerSize = 16;
    size = uint64(view, start + 8);
  } else if (size32 === 0) {
    size = containerEnd - start;
  }
  if (size < headerSize || start + size > containerEnd) {
    throw new Error(`MP4 ${type} box 大小无效`);
  }
  return { type, start, size, headerSize, end: start + size };
}

async function readTopLevelBox(file: Blob, start: number): Promise<BoxRange> {
  const first = new Uint8Array(await file.slice(start, Math.min(file.size, start + 16)).arrayBuffer());
  if (first.byteLength < 8) {
    throw new Error('MP4 顶层 box 头不完整');
  }
  const view = new DataView(first.buffer, first.byteOffset, first.byteLength);
  const size32 = view.getUint32(0);
  const type = boxType(first, 4);
  let headerSize = 8;
  let size = size32;
  if (size32 === 1) {
    if (first.byteLength < 16) {
      throw new Error(`MP4 ${type} 扩展 box 头不完整`);
    }
    headerSize = 16;
    size = uint64(view, 8);
  } else if (size32 === 0) {
    size = file.size - start;
  }
  if (size < headerSize || start + size > file.size) {
    throw new Error(`MP4 ${type} box 超出文件边界`);
  }
  return {
    type,
    start,
    size,
    headerSize,
    end: start + size,
  };
}

async function topLevelBoxes(
  file: File,
  onProgress?: MediaPreparationProgress,
): Promise<BoxRange[]> {
  const boxes: BoxRange[] = [];
  let offset = 0;
  while (offset < file.size) {
    const box = await readTopLevelBox(file, offset);
    boxes.push(box);
    offset = box.end;
    onProgress?.(Math.min(25, Math.round((offset / file.size) * 25)));
  }
  if (offset !== file.size) {
    throw new Error('MP4 顶层 box 没有完整覆盖文件');
  }
  return boxes;
}

function relocatedOffset(
  original: bigint,
  insertionOffset: number,
  moov: BoxRange,
): bigint {
  const insertion = BigInt(insertionOffset);
  const moovStart = BigInt(moov.start);
  const moovEnd = BigInt(moov.end);
  if (original >= moovStart && original < moovEnd) {
    throw new Error('MP4 媒体偏移错误地指向 moov 元数据');
  }
  if (original >= insertion && original < moovStart) {
    return original + BigInt(moov.size);
  }
  return original;
}

function patchMoovOffsets(
  bytes: Uint8Array,
  insertionOffset: number,
  moov: BoxRange,
): MoovPatchResult {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  let patchedOffsets = 0;
  let fragmented = false;
  const offsetTables: BoxRange[] = [];
  const containers = new Set(['moov', 'trak', 'mdia', 'minf', 'stbl']);

  const visit = (start: number, end: number) => {
    let offset = start;
    while (offset < end) {
      const box = parseBoxHeader(bytes, offset, end);
      const payload = box.start + box.headerSize;
      if (box.type === 'mvex') {
        fragmented = true;
      } else if (box.type === 'stco' || box.type === 'co64') {
        offsetTables.push(box);
      } else if (containers.has(box.type)) {
        visit(payload, box.end);
      }
      offset = box.end;
    }
    if (offset !== end) {
      throw new Error('MP4 容器 box 边界无效');
    }
  };

  visit(0, bytes.byteLength);
  if (fragmented) {
    return { fragmented, patchedOffsets: 0 };
  }
  offsetTables.forEach((box) => {
    const payload = box.start + box.headerSize;
    if (box.end - payload < 8) {
      throw new Error(`MP4 ${box.type} box 不完整`);
    }
    const count = view.getUint32(payload + 4);
    const width = box.type === 'stco' ? 4 : 8;
    const entriesStart = payload + 8;
    if (entriesStart + count * width > box.end) {
      throw new Error(`MP4 ${box.type} 偏移表不完整`);
    }
    for (let index = 0; index < count; index += 1) {
      const entry = entriesStart + index * width;
      const original = width === 4
        ? BigInt(view.getUint32(entry))
        : view.getBigUint64(entry);
      const relocated = relocatedOffset(original, insertionOffset, moov);
      if (width === 4) {
        if (relocated > BigInt(UINT32_MAX)) {
          throw new Error('MP4 文件需要把 stco 升级为 co64，当前浏览器优化器无法安全处理');
        }
        view.setUint32(entry, Number(relocated));
      } else {
        view.setBigUint64(entry, relocated);
      }
      patchedOffsets += 1;
    }
  });
  return { fragmented, patchedOffsets };
}

function isMp4(file: File): boolean {
  const type = file.type.toLowerCase();
  return file.name.toLowerCase().endsWith('.mp4')
    || type === 'video/mp4'
    || type === 'application/mp4';
}

export async function prepareMp4FastStart(
  file: File,
  onProgress?: MediaPreparationProgress,
): Promise<File> {
  if (!isMp4(file)) {
    return file;
  }
  if (file.size < 8) {
    throw new Error('MP4 文件为空或不完整');
  }

  const boxes = await topLevelBoxes(file, onProgress);
  if (boxes.some((box) => box.type === 'moof')) {
    return flattenFragmentedMp4(file, onProgress);
  }
  const ftyp = boxes.find((box) => box.type === 'ftyp');
  const moovs = boxes.filter((box) => box.type === 'moov');
  const mdats = boxes.filter((box) => box.type === 'mdat');
  if (!ftyp || moovs.length !== 1 || mdats.length === 0) {
    throw new Error('文件不是可识别的普通 MP4');
  }
  const moov = moovs[0];
  const firstMdat = mdats[0];
  if (moov.size > MAX_MOOV_SIZE) {
    throw new Error('MP4 moov 元数据异常过大，已停止浏览器处理');
  }
  if (ftyp.end > firstMdat.start || ftyp.end > moov.start) {
    throw new Error('MP4 顶层 box 顺序异常，无法安全优化');
  }

  onProgress?.(35);
  const moovBytes = new Uint8Array(await file.slice(moov.start, moov.end).arrayBuffer());
  const result = patchMoovOffsets(moovBytes, ftyp.end, moov);
  if (result.fragmented) {
    throw new Error('MP4 包含分片初始化信息但没有媒体片段，无法展平');
  }
  if (moov.start < firstMdat.start) {
    onProgress?.(100);
    return file;
  }
  if (result.patchedOffsets === 0) {
    throw new Error('MP4 中没有可修正的媒体偏移表');
  }

  onProgress?.(80);
  const output = new File([
    file.slice(0, ftyp.end),
    moovBytes,
    file.slice(ftyp.end, moov.start),
    file.slice(moov.end),
  ], file.name, {
    type: file.type || 'video/mp4',
    lastModified: file.lastModified,
  });
  if (output.size !== file.size) {
    throw new Error('MP4 faststart 重排后的文件大小不一致');
  }
  onProgress?.(100);
  return output;
}
