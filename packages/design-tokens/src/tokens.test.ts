import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { colors, cssVarName, radii, type ColorToken } from './index';
import { contrastRatio } from './contrast';

const css = readFileSync(fileURLToPath(new URL('./tokens.css', import.meta.url)), 'utf8');

describe('tokens.css stays in sync with index.ts', () => {
  it.each(Object.entries(colors))('color %s', (name, value) => {
    expect(css).toContain(`${cssVarName(name as ColorToken)}: ${value};`);
  });

  it.each(Object.entries(radii).filter(([k]) => k !== 'full'))('radius %s', (name, value) => {
    expect(css).toContain(`--radius-${name}: ${value}px;`);
  });
});

describe('accessible color pairings (WCAG 2.2 AA)', () => {
  const AA_TEXT = 4.5;
  const AA_UI = 3;

  it('body text on background and surface', () => {
    expect(contrastRatio(colors.textPrimary, colors.background)).toBeGreaterThanOrEqual(AA_TEXT);
    expect(contrastRatio(colors.textPrimary, colors.surface)).toBeGreaterThanOrEqual(AA_TEXT);
  });

  it('secondary text on background and surface', () => {
    expect(contrastRatio(colors.textSecondary, colors.background)).toBeGreaterThanOrEqual(AA_TEXT);
    expect(contrastRatio(colors.textSecondary, colors.surface)).toBeGreaterThanOrEqual(AA_TEXT);
  });

  it('primary button text', () => {
    expect(contrastRatio(colors.primaryForeground, colors.primary)).toBeGreaterThanOrEqual(AA_TEXT);
  });

  it('primary text on primary-light chips', () => {
    expect(contrastRatio(colors.primary, colors.primaryLight)).toBeGreaterThanOrEqual(AA_TEXT);
  });

  it('error text uses the strong danger shade', () => {
    expect(contrastRatio(colors.dangerStrong, colors.surface)).toBeGreaterThanOrEqual(AA_TEXT);
  });

  it('focus ring is visible against surfaces', () => {
    expect(contrastRatio(colors.focusRing, colors.surface)).toBeGreaterThanOrEqual(AA_UI);
    expect(contrastRatio(colors.focusRing, colors.background)).toBeGreaterThanOrEqual(AA_UI);
  });
});

describe('chart series', () => {
  it('are five distinct fixed slots, income first', async () => {
    const { chartSeries, chartRoles } = await import('./index');
    expect(new Set(chartSeries).size).toBe(5);
    expect(chartRoles).toEqual({ income: chartSeries[0], spending: chartSeries[1] });
  });
});
