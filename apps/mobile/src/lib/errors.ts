import { isApiError } from '@pocketwise/api-client';

export function errorMessage(e: unknown): string {
  return isApiError(e) ? e.message : 'Something went wrong. Please try again.';
}

/**
 * Maps field errors from a 400 response onto the form (when given), returning a summary message.
 */
export function applyApiError(e: unknown, setError?: (name: never, error: { message: string }) => void): string {
  if (setError && isApiError(e)) {
    for (const f of e.problem?.errors ?? []) setError(f.field as never, { message: f.message });
  }
  return errorMessage(e);
}
