import { colors } from '@pocketwise/design-tokens';
import { theme } from '@/theme';

describe('mobile theme', () => {
  it('is generated from the shared design tokens', () => {
    expect(theme.colors).toBe(colors);
    expect(theme.colors.primary).toBe('#315641');
  });
});
