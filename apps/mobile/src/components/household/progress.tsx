import { View } from 'react-native';
import { theme } from '@/theme';

/** Calm progress bar; the caller always states the meaning in words too. */
export function Progress({ percent, label, tone = 'default' }: { percent: number; label: string; tone?: 'default' | 'nearing' | 'over' }) {
  const width = Math.max(0, Math.min(100, percent));
  const fill = tone === 'over' ? theme.colors.accent : tone === 'nearing' ? theme.colors.warning : theme.colors.primary;
  return (
    <View
      accessible
      accessibilityRole="progressbar"
      accessibilityLabel={label}
      accessibilityValue={{ min: 0, max: 100, now: width }}
      style={{ height: 10, borderRadius: 999, backgroundColor: theme.colors.background, borderWidth: 1, borderColor: theme.colors.border, overflow: 'hidden' }}
    >
      <View style={{ width: `${width}%`, height: '100%', backgroundColor: fill, borderRadius: 999 }} />
    </View>
  );
}
