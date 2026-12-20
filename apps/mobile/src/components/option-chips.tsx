import { Pressable, Text, View } from 'react-native';
import { MIN_TOUCH, theme } from '@/theme';

/** Accessible single-choice chips (radio semantics) — used instead of a native picker for short lists. */
export function OptionChips<T extends string>({ label, options, value, onChange }: {
  label: string;
  options: { value: T; label: string }[];
  value: T;
  onChange: (v: T) => void;
}) {
  return (
    <View accessibilityRole="radiogroup" accessibilityLabel={label} style={{ gap: 8 }}>
      <Text style={{ fontSize: 14, fontWeight: '500', color: theme.colors.textPrimary }}>{label}</Text>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }}>
        {options.map((o) => {
          const selected = o.value === value;
          return (
            <Pressable
              key={o.value}
              accessibilityRole="radio"
              accessibilityState={{ selected }}
              accessibilityLabel={o.label}
              onPress={() => onChange(o.value)}
              style={{
                minHeight: MIN_TOUCH,
                justifyContent: 'center',
                paddingHorizontal: 14,
                borderRadius: theme.radii.full,
                borderWidth: 1,
                borderColor: selected ? theme.colors.primary : theme.colors.border,
                backgroundColor: selected ? theme.colors.primary : theme.colors.surface,
              }}
            >
              <Text style={{ color: selected ? theme.colors.primaryForeground : theme.colors.textPrimary, fontWeight: '500' }}>{o.label}</Text>
            </Pressable>
          );
        })}
      </View>
    </View>
  );
}

export const CURRENCY_OPTIONS = ['CAD', 'USD', 'EUR', 'GBP', 'AUD', 'NZD', 'MXN', 'CHF'].map((c) => ({ value: c, label: c }));

export const CANADIAN_TIMEZONES = [
  { value: 'America/St_Johns', label: 'Newfoundland' },
  { value: 'America/Halifax', label: 'Atlantic' },
  { value: 'America/Toronto', label: 'Eastern' },
  { value: 'America/Winnipeg', label: 'Central' },
  { value: 'America/Regina', label: 'Saskatchewan' },
  { value: 'America/Edmonton', label: 'Mountain' },
  { value: 'America/Vancouver', label: 'Pacific' },
];

export function timezoneOptions(current: string) {
  return CANADIAN_TIMEZONES.some((t) => t.value === current)
    ? CANADIAN_TIMEZONES
    : [...CANADIAN_TIMEZONES, { value: current, label: current.replace(/_/g, ' ') }];
}
