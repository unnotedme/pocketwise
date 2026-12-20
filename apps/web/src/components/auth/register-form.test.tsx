import { ApiError } from '@pocketwise/api-client';
import type { User } from '@pocketwise/types';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { RegisterForm } from './register-form';

vi.mock('next/link', () => ({ default: ({ children, href }: { children: React.ReactNode; href: string }) => <a href={href}>{children}</a> }));

async function fillValid() {
  await userEvent.type(screen.getByLabelText('What should we call you?'), 'Sam');
  await userEvent.type(screen.getByLabelText('Email'), 'sam@example.com');
  await userEvent.type(screen.getByLabelText('Password'), 'a-long-passphrase');
}

describe('RegisterForm', () => {
  it('requires accepting the terms', async () => {
    const onSubmit = vi.fn();
    render(<RegisterForm onSubmit={onSubmit} onSuccess={vi.fn()} />);
    await fillValid();
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    expect(await screen.findByText('Please accept the terms to continue')).toBeInTheDocument();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('explains the password rule up front', () => {
    render(<RegisterForm onSubmit={vi.fn()} onSuccess={vi.fn()} />);
    expect(screen.getByLabelText('Password')).toHaveAccessibleDescription(/At least 10 characters/);
  });

  it('sends the browser timezone with the registration', async () => {
    const onSubmit = vi.fn().mockResolvedValue({ id: '1' } as User);
    render(<RegisterForm onSubmit={onSubmit} onSuccess={vi.fn()} />);
    await fillValid();
    await userEvent.click(screen.getByRole('checkbox'));
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    await waitFor(() => expect(onSubmit).toHaveBeenCalled());
    expect(onSubmit.mock.calls[0]![0]).toMatchObject({
      displayName: 'Sam',
      email: 'sam@example.com',
      acceptTerms: true,
      timezone: expect.any(String),
    });
  });

  it('shows a duplicate-email error from the server', async () => {
    const onSubmit = vi.fn().mockRejectedValue(
      new ApiError(409, { type: 'about:blank', title: 'Conflict', status: 409, code: 'EMAIL_ALREADY_REGISTERED', detail: 'An account with this email already exists' }),
    );
    render(<RegisterForm onSubmit={onSubmit} onSuccess={vi.fn()} />);
    await fillValid();
    await userEvent.click(screen.getByRole('checkbox'));
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('already exists');
  });
});
