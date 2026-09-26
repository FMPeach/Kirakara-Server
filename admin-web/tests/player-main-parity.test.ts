import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { CONFIG_DEFAULTS } from '../src/features/player/engine/config';
import { genStroke } from '../src/features/player/engine/measure';
import { calcProgress } from '../src/features/player/engine/progress';

const originalDocument = globalThis.document;

beforeEach(() => {
  const body = {
    appendChild: () => undefined,
    removeChild: () => undefined,
  };
  Object.defineProperty(globalThis, 'document', {
    configurable: true,
    value: {
      body,
      createElement: (tagName: string) => {
        if (tagName === 'canvas') {
          return {
            getContext: () => ({
              font: '',
              fontKerning: 'none',
              measureText: () => ({
                actualBoundingBoxLeft: 2,
                actualBoundingBoxRight: 8,
                width: 10,
              }),
            }),
          };
        }
        return {
          style: {},
          scrollWidth: 10,
          textContent: '',
        };
      },
    },
  });
});

afterEach(() => {
  Object.defineProperty(globalThis, 'document', {
    configurable: true,
    value: originalDocument,
  });
});

describe('Kirakara Player main branch parity', () => {
  it('does not expose the HK-style experimental controls', () => {
    expect(CONFIG_DEFAULTS).not.toHaveProperty('charScaleX');
    expect(CONFIG_DEFAULTS).not.toHaveProperty('walkStartPct');
  });

  it('uses the main branch 32-direction circular stroke', () => {
    const shadows = genStroke('#000000', 1).split(',');

    expect(shadows).toHaveLength(32);
    expect(shadows).toContain('1.00px 0.00px 0px #000000');
    expect(shadows).toContain('0.98px 0.20px 0px #000000');
  });

  it('starts lyric clipping at the ink boundary without an HK-style gate', () => {
    const progress = calcProgress(
      '字',
      0,
      0,
      1,
      false,
      {
        fontSize: 10,
        fontFamily: 'sans-serif',
        fontBold: false,
        strokeWidth: 2,
      },
      undefined,
      undefined,
    );

    expect(progress.pct).toBeCloseTo(-21.4286, 3);
  });
});
