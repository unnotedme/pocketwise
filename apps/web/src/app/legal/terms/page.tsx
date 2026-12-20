import Link from 'next/link';

export const metadata = { title: 'Terms of Service' };

export default function TermsPage() {
  return (
    <main id="main" className="mx-auto max-w-2xl px-4 py-12">
      <h1 className="text-3xl">Terms of Service</h1>
      <p className="mt-4 rounded-md bg-primary-light/60 p-4 text-sm">
        Draft placeholder — the final Terms of Service require review by qualified legal counsel before the public beta.
      </p>
      <p className="mt-4 text-text-secondary">
        Pocketwise is a budgeting tool. It does not move money, give financial advice, or store bank passwords.
      </p>
      <Link href="/" className="mt-8 inline-block text-primary underline">Back to Pocketwise</Link>
    </main>
  );
}
