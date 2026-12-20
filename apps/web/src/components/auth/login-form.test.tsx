import { ApiError } from '@pocketwise/api-client';
import type { User } from '@pocketwise/types';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { LoginForm } from './login-form';

vi.mock('next/link', () => ({ default: ({ children, href }: { children: React.ReactNode; href: string }) => <a href={href}>{children}</a> }));

const user = { id: '1', displayName: 'Sam', onboardingCompleted: true } as User;

describe('LoginForm', () => {
  it('shows accessible validation errors without calling the API', async () => {
    const onSubmit = vi.fn();
    render(<LoginForm onSubmit={onSubmit} onSuccess={vi.fn()} />);
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    const email = screen.getByLabelText('Email');
    expect(await screen.findByText('Enter your email address')).toBeInTheDocument();
    expect(email).toHaveAttribute('aria-invalid', 'true');
    expect(email).toHaveAccessibleDescription('Enter your email address');
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('submits normalized credentials and reports success', async () => {
    const onSubmit = vi.fn().mockResolvedValue(user);
    const onSuccess = vi.fn();
    render(<LoginForm onSubmit={onSubmit} onSuccess={onSuccess} />);
    await userEvent.type(screen.getByLabelText('Email'), '  Sam@Example.com ');
    await userEvent.type(screen.getByLabelText('Password'), 'my-password');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    await waitFor(() => expect(onSuccess).toHaveBeenCalledWith(user));
    expect(onSubmit).toHaveBeenCalledWith({ email: 'sam@example.com', password: 'my-password' });
  });

  it('announces server errors', async () => {
    const onSubmit = vi.fn().mockRejectedValue(
      new ApiError(401, { type: 'about:blank', title: 'Unauthorized', status: 401, code: 'INVALID_CREDENTIALS', detail: 'Email or password is incorrect' }),
    );
    render(<LoginForm onSubmit={onSubmit} onSuccess={vi.fn()} />);
    await userEvent.type(screen.getByLabelText('Email'), 'sam@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'wrong');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect');
  });
});
