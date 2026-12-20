import Link from 'next/link';

export default function NotFound() {
  return (
    <main id="main" className="flex min-h-dvh flex-col items-center justify-center gap-3 px-4 text-center">
      <h1 className="text-3xl">We couldn&apos;t find that page</h1>
      <p className="text-text-secondary">It may have moved, or the link might be incomplete.</p>
      <Link href="/" className="font-medium text-primary underline">Go to Pocketwise</Link>
    </main>
  );
}
