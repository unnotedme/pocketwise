import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { LoginForm } from '@/components/login-form';

jest.mock('react-native-safe-area-context', () => ({ SafeAreaView: ({ children }: { children: React.ReactNode }) => children }));

describe('LoginForm (mobile)', () => {
  it('shows validation messages and does not submit when empty', async () => {
    const onSubmit = jest.fn();
    await render(<LoginForm onSubmit={onSubmit} />);
    await fireEvent.press(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByText('Enter your email address')).toBeTruthy();
    expect(screen.getByText('Enter your password')).toBeTruthy();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('submits normalized credentials', async () => {
    const onSubmit = jest.fn().mockResolvedValue(undefined);
    await render(<LoginForm onSubmit={onSubmit} />);
    await fireEvent.changeText(screen.getByLabelText('Email'), ' Sam@Example.com ');
    await fireEvent.changeText(screen.getByLabelText('Password'), 'a-long-passphrase');
    await fireEvent.press(screen.getByRole('button', { name: 'Sign in' }));
    await waitFor(() => expect(onSubmit).toHaveBeenCalledWith({ email: 'sam@example.com', password: 'a-long-passphrase' }));
  });

  it('shows a server error as an alert', async () => {
    const onSubmit = jest.fn().mockRejectedValue(new Error('boom'));
    await render(<LoginForm onSubmit={onSubmit} />);
    await fireEvent.changeText(screen.getByLabelText('Email'), 'sam@example.com');
    await fireEvent.changeText(screen.getByLabelText('Password'), 'whatever-123');
    await fireEvent.press(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('alert')).toBeTruthy();
    expect(screen.getByText('Something went wrong. Please try again.')).toBeTruthy();
  });
});
