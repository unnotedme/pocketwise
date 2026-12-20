import { Ionicons } from '@expo/vector-icons';
import { Text, View } from 'react-native';
import { text, theme } from '@/theme';
import { Badge, Card, Screen } from './ui';

/** Honest placeholder for a module that is on the roadmap but not built yet. */
export function PendingModule({ title, icon, summary, phase }: {
  title: string;
  icon: keyof typeof Ionicons.glyphMap;
  summary: string;
  phase: number;
}) {
  return (
    <Screen underHeader>
      <Text style={text.title} accessibilityRole="header">{title}</Text>
      <Card style={{ alignItems: 'center', paddingVertical: theme.spacing[10] }}>
        <View style={{ backgroundColor: theme.colors.primaryLight, borderRadius: 999, padding: 12 }}>
          <Ionicons name={icon} size={24} color={theme.colors.primary} accessibilityElementsHidden importantForAccessibility="no" />
        </View>
        <Text style={[text.heading, { textAlign: 'center' }]}>{title} isn&apos;t available yet</Text>
        <Text style={[text.muted, { textAlign: 'center' }]}>{summary}</Text>
        <Badge label={`Planned for roadmap phase ${phase}`} />
      </Card>
    </Screen>
  );
}
