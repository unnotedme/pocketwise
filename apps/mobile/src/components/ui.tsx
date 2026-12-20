import { forwardRef, useId, type ComponentRef, type ReactNode } from 'react';
import {
  ActivityIndicator,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
  type TextInputProps,
  type ViewStyle,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { MIN_TOUCH, softShadow, text, theme } from '@/theme';

const { colors, radii, spacing } = theme;

/** `underHeader`: the screen sits below a navigator header, which already handles the top inset. */
export function Screen({ children, scroll = true, underHeader = false }: { children: ReactNode; scroll?: boolean; underHeader?: boolean }) {
  const content = <View style={styles.screenInner}>{children}</View>;
  return (
    <SafeAreaView style={styles.screen} edges={underHeader ? ['left', 'right'] : ['top', 'left', 'right']}>
      {scroll ? <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ flexGrow: 1 }}>{content}</ScrollView> : content}
    </SafeAreaView>
  );
}

export function Card({ children, style }: { children: ReactNode; style?: ViewStyle }) {
  return <View style={[styles.card, softShadow, style]}>{children}</View>;
}

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger';

export function Button({ label, onPress, variant = 'primary', loading = false, disabled = false, accessibilityHint }: {
  label: string;
  onPress: () => void;
  variant?: ButtonVariant;
  loading?: boolean;
  disabled?: boolean;
  accessibilityHint?: string;
}) {
  const palette = {
    primary: { bg: colors.primary, fg: colors.primaryForeground },
    secondary: { bg: colors.primaryLight, fg: colors.primary },
    ghost: { bg: 'transparent', fg: colors.primary },
    danger: { bg: colors.dangerStrong, fg: '#FFFFFF' },
  }[variant];
  const isDisabled = disabled || loading;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityHint={accessibilityHint}
      accessibilityState={{ disabled: isDisabled, busy: loading }}
      disabled={isDisabled}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        { backgroundColor: palette.bg, opacity: isDisabled ? 0.6 : pressed ? 0.85 : 1 },
      ]}
    >
      {loading ? <ActivityIndicator color={palette.fg} /> : <Text style={[styles.buttonLabel, { color: palette.fg }]}>{label}</Text>}
    </Pressable>
  );
}

export const TextField = forwardRef<ComponentRef<typeof TextInput>, TextInputProps & { label: string; error?: string; hint?: string }>(
  ({ label, error, hint, style, ...props }, ref) => {
    const id = useId();
    return (
      <View style={styles.field}>
        <Text style={styles.label} nativeID={`${id}-label`}>{label}</Text>
        <TextInput
          ref={ref}
          accessibilityLabel={label}
          accessibilityLabelledBy={`${id}-label`}
          accessibilityHint={error ?? hint}
          placeholderTextColor={colors.textSecondary}
          style={[styles.input, error ? { borderColor: colors.dangerStrong } : null, style]}
          {...props}
        />
        {error ? (
          <Text style={text.error} accessibilityLiveRegion="polite">{error}</Text>
        ) : hint ? (
          <Text style={text.muted}>{hint}</Text>
        ) : null}
      </View>
    );
  },
);
TextField.displayName = 'TextField';

export function FormError({ message }: { message: string | null }) {
  if (!message) return null;
  return (
    <View accessible accessibilityRole="alert" accessibilityLiveRegion="assertive" style={styles.formError}>
      <Text style={text.body}>{message}</Text>
    </View>
  );
}

export function Badge({ label }: { label: string }) {
  return (
    <View style={styles.badge}>
      <Text style={{ color: colors.primary, fontSize: 12, fontWeight: '500' }}>{label}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background },
  screenInner: { flex: 1, padding: spacing[5], gap: spacing[4] },
  card: { backgroundColor: colors.surface, borderRadius: radii.lg, borderWidth: 1, borderColor: colors.border, padding: spacing[5], gap: spacing[2] },
  button: { minHeight: MIN_TOUCH + 4, borderRadius: radii.md, alignItems: 'center', justifyContent: 'center', paddingHorizontal: spacing[5] },
  buttonLabel: { fontSize: 16, fontWeight: '600' },
  field: { gap: spacing[1] + 2 },
  label: { fontSize: 14, fontWeight: '500', color: colors.textPrimary },
  input: { minHeight: MIN_TOUCH + 4, borderWidth: 1, borderColor: colors.border, borderRadius: radii.md, backgroundColor: colors.surface, paddingHorizontal: spacing[3], fontSize: 16, color: colors.textPrimary },
  formError: { borderRadius: radii.md, borderWidth: 1, borderColor: colors.danger, backgroundColor: '#FBEDEC', padding: spacing[3] },
  badge: { alignSelf: 'flex-start', backgroundColor: colors.primaryLight, borderRadius: radii.full, paddingHorizontal: 10, paddingVertical: 2 },
});
