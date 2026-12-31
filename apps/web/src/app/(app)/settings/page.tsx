'use client';

import Link from 'next/link';
import { CategoriesSection } from '@/components/settings/categories-section';
import { DataExport } from '@/components/settings/data-export';
import { NotificationsSection } from '@/components/settings/notifications-section';
import { ChangePasswordForm, DeleteAccountDialog } from '@/components/settings/security-section';
import { ProfileForm } from '@/components/settings/profile-form';
import { VerifyEmailBanner } from '@/components/layout/verify-email-banner';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { PageHeader } from '@/components/ui/page-header';
import { useAuth } from '@/lib/auth-context';

export default function SettingsPage() {
  const { user, setUser } = useAuth();
  if (!user) return null;
  return (
    <>
      <PageHeader title="Settings" description="Your profile, preferences and privacy." />
      {!user.emailVerified && <VerifyEmailBanner email={user.email} />}
      <div className="flex max-w-3xl flex-col gap-10">
        <Card flat>
          <CardHeader>
            <CardTitle>Profile & preferences</CardTitle>
            <CardDescription>Signed in as {user.email}</CardDescription>
          </CardHeader>
          <ProfileForm user={user} onSaved={setUser} />
        </Card>
        <Card flat id="notifications" className="scroll-mt-24">
          <CardHeader>
            <CardTitle>Notifications</CardTitle>
            <CardDescription>
              Choose which reminders you get and where. Reminders are gentle nudges, never judgments.
            </CardDescription>
          </CardHeader>
          <NotificationsSection />
        </Card>
        <Card flat>
          <CardHeader>
            <CardTitle>Categories</CardTitle>
            <CardDescription>Group your spending and income the way that makes sense to you.</CardDescription>
          </CardHeader>
          <CategoriesSection />
        </Card>
        <Card flat>
          <CardHeader>
            <CardTitle>Password</CardTitle>
            <CardDescription>
              {user?.hasPassword === false
                ? 'You sign in with Google or Apple, so there’s no Pocketwise password on this account.'
                : 'Changing your password signs you out on other devices.'}
            </CardDescription>
          </CardHeader>
          {user?.hasPassword === false ? (
            <p className="text-sm">
              To add one, use <Link href="/forgot-password" className="text-primary underline underline-offset-4">Forgot password</Link> with{' '}
              {user.email}; we’ll email you a link to set it.
            </p>
          ) : (
            <ChangePasswordForm />
          )}
        </Card>
        <Card flat>
          <CardHeader>
            <CardTitle>Your data</CardTitle>
            <CardDescription>
              Download everything Pocketwise holds about you (profile, accounts, transactions, bills, income, budgets, goals,
              reminders) as a JSON file. Bank access keys and passwords are never included.
            </CardDescription>
          </CardHeader>
          <DataExport />
        </Card>
        <Card flat>
          <CardHeader>
            <CardTitle>Delete account</CardTitle>
            <CardDescription>
              Permanently removes your personal information. Pocketwise keeps a minimal security log as described in
              the Privacy Policy.
            </CardDescription>
          </CardHeader>
          <DeleteAccountDialog />
        </Card>
      </div>
    </>
  );
}
