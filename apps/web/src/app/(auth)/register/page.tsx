'use client';

import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { RegisterForm } from '@/components/auth/register-form';
import { useAuth } from '@/lib/auth-context';

export default function RegisterPage() {
  const { register } = useAuth();
  const router = useRouter();
  return (
    <>
      <h1 className="text-2xl">Create your account</h1>
      <p className="mb-6 mt-1 text-text-secondary">It takes about a minute. No bank connection needed.</p>
      <RegisterForm onSubmit={register} onSuccess={() => router.replace('/onboarding')} />
      <p className="mt-6 text-center text-sm text-text-secondary">
        Already have an account? <Link href="/login" className="font-medium text-primary underline underline-offset-4 hover:decoration-2">Sign in</Link>
      </p>
    </>
  );
}
