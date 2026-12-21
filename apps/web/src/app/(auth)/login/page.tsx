'use client';

import Link from 'next/link';
import { useRouter, useSearchParams } from 'next/navigation';
import { Suspense } from 'react';
import { LoginForm } from '@/components/auth/login-form';
import { SocialSignIn } from '@/components/auth/social-sign-in';
import { useAuth } from '@/lib/auth-context';

function safeNext(next: string | null): string {
  // Only allow same-site relative paths to prevent open redirects.
  return next && next.startsWith('/') && !next.startsWith('//') ? next : '/dashboard';
}

function LoginContent() {
  const { login } = useAuth();
  const router = useRouter();
  const params = useSearchParams();
  return (
    <>
      <h1 className="text-2xl">Welcome back</h1>
      <p className="mb-6 mt-1 text-text-secondary">Sign in to see where your money stands.</p>
      {params.get('reset') === '1' && (
        <p role="status" className="mb-4 rounded-md bg-primary-light/60 p-3 text-sm">Your password was updated. Sign in with your new password.</p>
      )}
      <SocialSignIn onSuccess={(user) => router.replace(user.onboardingCompleted ? safeNext(params.get('next')) : '/onboarding')} />
      <LoginForm
        onSubmit={login}
        onSuccess={(user) => router.replace(user.onboardingCompleted ? safeNext(params.get('next')) : '/onboarding')}
      />
      <p className="mt-6 text-center text-sm text-text-secondary">
        New to Pocketwise? <Link href="/register" className="font-medium text-primary underline underline-offset-4 hover:decoration-2">Create an account</Link>
      </p>
    </>
  );
}

export default function LoginPage() {
  return (
    <Suspense>
      <LoginContent />
    </Suspense>
  );
}
