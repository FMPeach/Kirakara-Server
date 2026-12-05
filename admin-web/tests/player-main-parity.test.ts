import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { CONFIG_DEFAULTS, normalizeConfig } from '../src/features/player/engine/config';
import {
  cpLength,
  genStroke,
  measureTotalWidth,
} from '../src/features/player/engine/measure';
import { calcProgress } from '../src/features/player/engine/progress';
import { readPages } from '../src/features/player/engine/multiline';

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
          scrollWidth: 99,
          textContent: '',
          getBoundingClientRect: () => ({ width: 10.5 }),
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

  it('drops legacy experimental multiline coordinates during normalization', () => {
    const config = normalizeConfig({
      lineM1X: 10,
      lineM1Y: 20,
      line0X: 30,
      line0Y: 40,
      multilineRows: 4,
    });

    expect(config).not.toHaveProperty('lineM1X');
    expect(config).not.toHaveProperty('lineM1Y');
    expect(config).not.toHaveProperty('line0X');
    expect(config).not.toHaveProperty('line0Y');
    expect(config).not.toHaveProperty('multilineRows');
  });

  it('recognizes a page marker after time and role prefixes', () => {
    const plan = readPages('[00:01:00]【@主唱】【>LR】左[00:02:00]');

    expect(plan.pages).toEqual([{ alignment: 'LR', sourceLine: 1 }]);
    expect(plan.lines[0]).toBe('[00:01:00]【@主唱】左[00:02:00]');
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

    expect(progress.pct).toBeCloseTo(-20.6897, 3);
    expect(progress.startFrac).toBe(progress.pct);
  });

  it('counts supplementary-plane characters by Unicode code point', () => {
    expect(cpLength('𠀀')).toBe(1);
    expect(cpLength('A𠀀B')).toBe(3);
  });

  it('keeps subpixel DOM measurement instead of rounding to scrollWidth', () => {
    expect(measureTotalWidth('subpixel-probe', 11, 'sans-serif', 0, 'normal'))
      .toBe(10.5);
  });
});
