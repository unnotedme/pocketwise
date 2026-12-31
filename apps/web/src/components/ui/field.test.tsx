import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { Field } from './field';
import { Input } from './input';

describe('Field', () => {
  it('links label, hint and error to the control', () => {
    const { rerender } = render(
      <Field label="Amount" hint="In Canadian dollars">
        <Input />
      </Field>,
    );
    const input = screen.getByLabelText('Amount');
    expect(input).toHaveAccessibleDescription('In Canadian dollars');
    expect(input).not.toHaveAttribute('aria-invalid');

    rerender(
      <Field label="Amount" hint="In Canadian dollars" error="Enter an amount like 12.34">
        <Input />
      </Field>,
    );
    expect(screen.getByLabelText('Amount')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByLabelText('Amount')).toHaveAccessibleDescription(
      'Enter an amount like 12.34',
    );
  });
});
