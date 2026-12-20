'use client';

import { FREQUENCIES, FREQUENCY_LABELS, describeSchedule, type Frequency } from '@pocketwise/types';
import type { FieldErrors, UseFormRegister, UseFormWatch } from 'react-hook-form';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';

const MONTH_DAYS = Array.from({ length: 31 }, (_, i) => i + 1);

interface ScheduleFormShape {
  schedule: {
    frequency: Frequency;
    startDate: string;
    dayOfMonth?: unknown;
    secondDayOfMonth?: unknown;
    endDate?: string;
  };
}

/**
 * Frequency, first date and (where relevant) day-of-month fields, with a plain-language summary.
 * Generic over any form that has a `schedule` object.
 */
export function ScheduleFields<T extends ScheduleFormShape>({
  register,
  watch,
  errors,
  startLabel,
  frequencies = FREQUENCIES,
}: {
  register: UseFormRegister<T>;
  watch: UseFormWatch<T>;
  errors?: FieldErrors<T>['schedule'];
  startLabel: string;
  frequencies?: readonly Frequency[];
}) {
  // react-hook-form's path typing can't see through the generic, so paths are cast once here.
  const reg = register as unknown as UseFormRegister<ScheduleFormShape>;
  const schedule = (watch as unknown as UseFormWatch<ScheduleFormShape>)('schedule');
  const err = errors as FieldErrors<ScheduleFormShape>['schedule'];
  const frequency = schedule?.frequency ?? 'MONTHLY';
  const monthBased = frequency === 'MONTHLY' || frequency === 'QUARTERLY';
  const summary =
    schedule?.startDate && /^\d{4}-\d{2}-\d{2}$/.test(schedule.startDate)
      ? describeSchedule({
          frequency,
          startDate: schedule.startDate,
          dayOfMonth: schedule.dayOfMonth ? Number(schedule.dayOfMonth) : undefined,
          secondDayOfMonth: schedule.secondDayOfMonth ? Number(schedule.secondDayOfMonth) : undefined,
        })
      : null;

  return (
    <div className="flex flex-col gap-4 rounded-md border border-border p-4">
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="How often" error={err?.frequency?.message}>
          <Select {...reg('schedule.frequency')}>
            {frequencies.map((f) => (
              <option key={f} value={f}>
                {FREQUENCY_LABELS[f]}
              </option>
            ))}
          </Select>
        </Field>
        <Field label={startLabel} error={err?.startDate?.message}>
          <Input type="date" {...reg('schedule.startDate')} />
        </Field>
      </div>
      {monthBased && (
        <Field
          label="Day of the month"
          error={err?.dayOfMonth?.message}
          hint="If a month is shorter, we use its last day. Choose 31 for “last day of the month”."
        >
          <Select {...reg('schedule.dayOfMonth')}>
            <option value="">Same day as the date above</option>
            {MONTH_DAYS.map((d) => (
              <option key={d} value={d}>
                {d === 31 ? '31 (last day)' : d}
              </option>
            ))}
          </Select>
        </Field>
      )}
      {frequency === 'TWICE_MONTHLY' && (
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="First day" error={err?.dayOfMonth?.message}>
            <Select {...reg('schedule.dayOfMonth')}>
              <option value="">15th (default)</option>
              {MONTH_DAYS.slice(0, 30).map((d) => (
                <option key={d} value={d}>
                  {d}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Second day" error={err?.secondDayOfMonth?.message}>
            <Select {...reg('schedule.secondDayOfMonth')}>
              <option value="">Last day (default)</option>
              {MONTH_DAYS.slice(1).map((d) => (
                <option key={d} value={d}>
                  {d === 31 ? '31 (last day)' : d}
                </option>
              ))}
            </Select>
          </Field>
        </div>
      )}
      {frequency !== 'ONCE' && frequency !== 'IRREGULAR' && (
        <Field label="Ends on (optional)" error={err?.endDate?.message}>
          <Input type="date" {...reg('schedule.endDate')} />
        </Field>
      )}
      {summary && (
        <p className="text-sm text-text-secondary" aria-live="polite">
          {summary}
        </p>
      )}
    </div>
  );
}

/** Converts form values (strings from selects) into the API's schedule shape. */
export function toSchedulePayload(s: {
  frequency: Frequency;
  startDate: string;
  dayOfMonth?: number | string;
  secondDayOfMonth?: number | string;
  endDate?: string;
}) {
  const num = (v: unknown) => (v === undefined || v === '' || v === null ? undefined : Number(v));
  return {
    frequency: s.frequency,
    startDate: s.startDate,
    dayOfMonth: num(s.dayOfMonth),
    secondDayOfMonth: s.frequency === 'TWICE_MONTHLY' ? num(s.secondDayOfMonth) : undefined,
    endDate: s.endDate || undefined,
  };
}
