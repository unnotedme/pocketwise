import { isApiError } from '@pocketwise/api-client';

export function errorMessage(e: unknown): string {
  return isApiError(e) ? e.message : 'Something went wrong. Please try again.';
}
