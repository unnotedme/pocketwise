import { colors, radii, shadows, spacing, typography } from '@pocketwise/design-tokens';
import { Platform, type TextStyle, type ViewStyle } from 'react-native';

/** React Native theme generated from the shared design tokens (single source of truth). */
export const theme = { colors, radii, spacing, typography };

const [baseSize, baseLine] = typography.scale.base;

export const text = {
  title: { fontSize: typography.scale['2xl'][0], lineHeight: typography.scale['2xl'][1], fontWeight: '600', color: colors.textPrimary },
  heading: { fontSize: typography.scale.lg[0], lineHeight: typography.scale.lg[1], fontWeight: '600', color: colors.textPrimary },
  body: { fontSize: baseSize, lineHeight: baseLine, color: colors.textPrimary },
  muted: { fontSize: typography.scale.sm[0], lineHeight: typography.scale.sm[1], color: colors.textSecondary },
  error: { fontSize: typography.scale.sm[0], lineHeight: typography.scale.sm[1], color: colors.dangerStrong },
} satisfies Record<string, TextStyle>;

/** Soft shadow equivalent of tokens.shadows.soft for native platforms. */
export const softShadow: ViewStyle = Platform.select({
  ios: { shadowColor: colors.textPrimary, shadowOpacity: 0.06, shadowRadius: 12, shadowOffset: { width: 0, height: 4 } },
  android: { elevation: 2 },
  default: { boxShadow: shadows.soft } as ViewStyle,
}) as ViewStyle;

/** Minimum touch target (WCAG 2.5.8 / platform guidelines). */
export const MIN_TOUCH = 44;
