import {
  CONFIG_DEFAULTS,
  EXIT_BUF,
  getEntryBuf,
  getLine2Y,
  normalizeConfig,
} from './engine/config';
import { parseLyrics } from './engine/parser';
import { getSongTitleTimeline } from './engine/title';

export interface KrlCharacter {
  text: string;
  startTime: number;
  endTime: number;
  roles?: string[];
  [key: string]: unknown;
}

export interface KrlLine {
  startTime: number;
  endTime: number;
  entryTime?: number;
  walkDoneTime?: number;
  paragraph: number;
  lineInParagraph: number;
  chars: KrlCharacter[];
  [key: string]: unknown;
}

export interface PlayerConfig {
  bgColor: string;
  line1X: number;
  line1Y: number;
  line2Right: number;
  line2Y: number;
  songTitle: Record<string, unknown>;
  characterProfiles: Record<string, Record<string, unknown>>;
  [key: string]: unknown;
}

export interface KrlProject {
  config: PlayerConfig;
  lyrics: KrlLine[];
  entryBuffer: number;
  timelineMin: number;
  titleBackgroundUrl?: string;
}

export interface ActiveKrlLines {
  line1?: KrlLine;
  line2?: KrlLine;
}

function closingBrace(source: string, start: number): number {
  let depth = 0;
  let quoted = false;
  let escaped = false;
  for (let index = start; index < source.length; index += 1) {
    const character = source[index];
    if (quoted) {
      if (escaped) {
        escaped = false;
      } else if (character === '\\') {
        escaped = true;
      } else if (character === '"') {
        quoted = false;
      }
      continue;
    }
    if (character === '"') {
      quoted = true;
    } else if (character === '{') {
      depth += 1;
    } else if (character === '}') {
      depth -= 1;
      if (depth === 0) {
        return index + 1;
      }
    }
  }
  throw new Error('KRL 配置块没有正确结束');
}

function imageDataUrl(value: unknown): string | undefined {
  if (!value || typeof value !== 'object') {
    return undefined;
  }
  const image = value as { mime?: unknown; base64?: unknown };
  if (
    typeof image.mime !== 'string'
    || !image.mime.startsWith('image/')
    || typeof image.base64 !== 'string'
  ) {
    return undefined;
  }
  const base64 = image.base64.replace(/\s/g, '');
  if (!/^[A-Za-z0-9+/]*={0,2}$/.test(base64)) {
    return undefined;
  }
  return `data:${image.mime};base64,${base64}`;
}

function hydrateImages(config: Record<string, unknown>): string | undefined {
  const songTitle = config.songTitle;
  let titleBackgroundUrl: string | undefined;
  if (songTitle && typeof songTitle === 'object') {
    const prelude = (songTitle as { prelude?: unknown }).prelude;
    if (prelude && typeof prelude === 'object') {
      const mutablePrelude = prelude as Record<string, unknown>;
      titleBackgroundUrl = imageDataUrl(mutablePrelude.backgroundImage);
      delete mutablePrelude.backgroundImage;
    }
  }

  const profiles = config.characterProfiles;
  if (profiles && typeof profiles === 'object') {
    Object.values(profiles).forEach((profile) => {
      if (!profile || typeof profile !== 'object') {
        return;
      }
      const mutableProfile = profile as Record<string, unknown>;
      const imageUrl = imageDataUrl(mutableProfile.image);
      if (imageUrl) {
        mutableProfile.image = imageUrl;
      } else if (typeof mutableProfile.image !== 'string') {
        delete mutableProfile.image;
      }
    });
  }
  return titleBackgroundUrl;
}

function parseDocument(source: string): {
  config: Record<string, unknown>;
  lyricsSource: string;
  titleBackgroundUrl?: string;
} {
  const header = /^config\s*\{/m.exec(source);
  if (!header || header.index === undefined) {
    return { config: {}, lyricsSource: source };
  }
  const start = header.index + header[0].length - 1;
  const end = closingBrace(source, start);
  const rawJson = source.slice(start, end).replace(/,(\s*[}\]])/g, '$1');
  const parsed = JSON.parse(rawJson) as Record<string, unknown>;
  const defaults = CONFIG_DEFAULTS as Record<string, unknown>;
  Object.entries(parsed).forEach(([key, value]) => {
    if (
      value === ''
      && defaults[key] !== ''
      && defaults[key] !== undefined
      && defaults[key] !== null
    ) {
      delete parsed[key];
    }
  });
  return {
    config: parsed,
    lyricsSource: source.slice(end).trim(),
    titleBackgroundUrl: hydrateImages(parsed),
  };
}

export function parseKrlProject(source: string): KrlProject {
  const document = parseDocument(source);
  const config = normalizeConfig(document.config) as PlayerConfig;
  const entryBuffer = getEntryBuf(config) as number;
  const lyrics = parseLyrics(document.lyricsSource, entryBuffer, config) as KrlLine[];
  const titleTimeline = getSongTitleTimeline(config.songTitle) as { prepend?: number };
  return {
    config,
    lyrics,
    entryBuffer,
    timelineMin: -Math.max(0, Number(titleTimeline.prepend) || 0),
    titleBackgroundUrl: document.titleBackgroundUrl,
  };
}

export function selectActiveLines(
  project: KrlProject,
  time: number,
): ActiveKrlLines {
  let line1: KrlLine | undefined;
  let line2: KrlLine | undefined;
  let line1Paragraph = -1;
  let line2Paragraph = -1;
  let line1Walking = false;
  let line2Walking = false;

  project.lyrics.forEach((line) => {
    const entryTime = line.entryTime ?? line.startTime - project.entryBuffer;
    if (time < entryTime || time > line.endTime + EXIT_BUF) {
      return;
    }
    const walking = time < (line.walkDoneTime ?? line.endTime);
    if (line.lineInParagraph % 2 === 0) {
      if (line.paragraph !== line1Paragraph || !line1Walking) {
        line1 = line;
        line1Paragraph = line.paragraph;
        line1Walking = walking;
      }
    } else if (line.paragraph !== line2Paragraph || !line2Walking) {
      line2 = line;
      line2Paragraph = line.paragraph;
      line2Walking = walking;
    }
  });
  return { line1, line2 };
}

export function line2Position(config: PlayerConfig): number {
  return getLine2Y(config) as number;
}
