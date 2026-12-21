/**
 * Pocketwise design tokens — the single source of truth for brand values.
 * Web consumes them through `tokens.css` (Tailwind v4 @theme); mobile imports this module directly.
 * A test keeps tokens.css in sync with these values.
 */

export const colors = {
  primary: '#315641',
  primaryLight: '#DCE9DF',
  primaryForeground: '#FFFFFF',
  background: '#F7F6F0',
  surface: '#FFFFFF',
  secondary: '#B9C7B2',
  accent: '#C98267',
  textPrimary: '#26352D',
  textSecondary: '#5F6B63',
  border: '#E6E8E1',
  success: '#48856A',
  warning: '#D39B50',
  danger: '#C66D68',
  dangerStrong: '#A4504B',
  focusRing: '#315641',
} as const;

export type ColorToken = keyof typeof colors;

/** 4px base scale. */
export const spacing = {
  0: 0,
  1: 4,
  2: 8,
  3: 12,
  4: 16,
  5: 20,
  6: 24,
  8: 32,
  10: 40,
  12: 48,
  16: 64,
} as const;

export const radii = {
  sm: 8,
  md: 12,
  lg: 16,
  xl: 24,
  full: 9999,
} as const;

export const typography = {
  fontFamily: {
    sans: 'Inter',
    sansFallback: 'system-ui, -apple-system, "Segoe UI", Roboto, sans-serif',
  },
  /** [fontSize px, lineHeight px] */
  scale: {
    xs: [12, 16],
    sm: [14, 20],
    base: [16, 24],
    lg: [18, 28],
    xl: [20, 28],
    '2xl': [24, 32],
    '3xl': [30, 38],
    '4xl': [36, 44],
  },
  weight: {
    regular: '400',
    medium: '500',
    semibold: '600',
    bold: '700',
  },
} as const;

export const shadows = {
  soft: '0 1px 2px rgba(38, 53, 45, 0.04), 0 4px 16px rgba(38, 53, 45, 0.06)',
  raised: '0 2px 4px rgba(38, 53, 45, 0.06), 0 12px 32px rgba(38, 53, 45, 0.08)',
} as const;

export const motion = {
  durationFast: 120,
  durationBase: 200,
  easing: 'cubic-bezier(0.2, 0, 0, 1)',
} as const;

/**
 * Chart series, in fixed order (never cycled; series past five fold into "Other"). The dataviz reference
 * categorical slots, validated for colour-vision deficiency on light surfaces. Slots 2–5 sit below 3:1 on white,
 * so every chart pairs them with direct labels and a table view. Single-series bars use `colors.primary`.
 */
export const chartSeries = ['#257DE0', '#F47230', '#00B894', '#F2A600', '#EE7FAC'] as const;

/** Income vs spending charts: income is series 1, spending series 2 (identity is also in the labels). */
export const chartRoles = { income: chartSeries[0], spending: chartSeries[1] } as const;

export const tokens = { colors, spacing, radii, typography, shadows, motion } as const;
export type Tokens = typeof tokens;

/** Maps a camelCase color token to its CSS custom property name, e.g. textPrimary → --color-text-primary. */
export function cssVarName(token: ColorToken): string {
  return `--color-${token.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`)}`;
}
