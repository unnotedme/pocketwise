'use client';

import type { Ownership } from '@pocketwise/types';
import { Checkbox } from '@/components/ui/checkbox';
import { Field } from '@/components/ui/field';
import { Select } from '@/components/ui/select';
import { useAuth } from '@/lib/auth-context';
import { useMyHousehold } from '@/lib/queries';

/**
 * "Share with my household" for a record. Renders nothing when the user isn't in a household, so
 * personal-only users never see household concepts.
 */
export function ShareCheckbox({
  ownership,
  onChange,
  noun,
  hint,
}: {
  ownership: Ownership;
  onChange: (o: Ownership) => void;
  noun: string;
  hint?: string;
}) {
  const { data } = useMyHousehold();
  const household = data?.household;
  if (!household) return null;
  return (
    <Checkbox
      label={`Share this ${noun} with ${household.name}`}
      hint={hint ?? 'Other members can see it but can’t change it. Unshared items stay private to you.'}
      checked={ownership === 'SHARED'}
      onChange={(e) => onChange(e.target.checked ? 'SHARED' : 'PRIVATE')}
    />
  );
}

/** Who pays a shared bill. Empty value means "me". */
export function ResponsibleSelect({ value, onChange }: { value: string; onChange: (userId: string) => void }) {
  const { data } = useMyHousehold();
  const { user } = useAuth();
  const members = data?.household?.members ?? [];
  if (members.length < 2) return null;
  return (
    <Field label="Who usually pays it" hint="It counts toward their available-to-spend, not everyone’s.">
      <Select value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">Me</option>
        {members
          .filter((m) => m.userId !== user?.id)
          .map((m) => (
            <option key={m.userId} value={m.userId}>
              {m.displayName}
            </option>
          ))}
      </Select>
    </Field>
  );
}
