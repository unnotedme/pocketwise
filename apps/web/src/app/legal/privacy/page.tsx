import Link from 'next/link';

export const metadata = { title: 'Privacy Policy' };

export default function PrivacyPage() {
  return (
    <main id="main" className="mx-auto max-w-2xl px-4 py-12">
      <h1 className="text-3xl">Privacy Policy</h1>
      <p className="mt-4 rounded-md bg-primary-light/60 p-4 text-sm">
        Draft placeholder — the final Privacy Policy (PIPEDA and applicable provincial laws) requires professional review
        before the public beta.
      </p>
      <ul className="mt-4 list-disc space-y-2 pl-6 text-text-secondary">
        <li>We collect only what is needed to run your budget.</li>
        <li>Private transactions are never visible to other household members.</li>
        <li>You can delete your account at any time from Settings.</li>
      </ul>
      <Link href="/" className="mt-8 inline-block text-primary underline">Back to Pocketwise</Link>
    </main>
  );
}
