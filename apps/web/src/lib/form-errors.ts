import { isApiError } from '@pocketwise/api-client';
import type { FieldValues, Path, UseFormSetError } from 'react-hook-form';

/** Copies server field errors onto the form and returns a friendly message for the form-level alert. */
export function applyApiError<T extends FieldValues>(error: unknown, setError?: UseFormSetError<T>): string {
  if (!isApiError(error)) return 'Something went wrong. Please try again.';
  if (setError) {
    for (const [field, message] of Object.entries(error.fieldErrors)) {
      setError(field as Path<T>, { type: 'server', message });
    }
  }
  return error.message;
}
