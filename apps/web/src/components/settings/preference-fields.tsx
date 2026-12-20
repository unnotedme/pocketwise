'use client';

import { SUPPORTED_CURRENCIES } from '@pocketwise/validation';
import { useQuery } from '@tanstack/react-query';
import { forwardRef, type SelectHTMLAttributes } from 'react';
import { Select } from '@/components/ui/select';
import { api } from '@/lib/api';

const CURRENCY_NAMES: Record<string, string> = {
  CAD: 'Canadian dollar', USD: 'US dollar', EUR: 'Euro', GBP: 'British pound',
  AUD: 'Australian dollar', NZD: 'New Zealand dollar', MXN: 'Mexican peso', CHF: 'Swiss franc',
};

export const CurrencySelect = forwardRef<HTMLSelectElement, SelectHTMLAttributes<HTMLSelectElement>>((props, ref) => (
  <Select ref={ref} {...props}>
    {SUPPORTED_CURRENCIES.map((code) => (
      <option key={code} value={code}>{code} — {CURRENCY_NAMES[code]}</option>
    ))}
  </Select>
));
CurrencySelect.displayName = 'CurrencySelect';

function label(zone: string): string {
  return zone.replace(/_/g, ' ').replace('/', ' / ');
}

export const TimezoneSelect = forwardRef<HTMLSelectElement, SelectHTMLAttributes<HTMLSelectElement>>((props, ref) => {
  const { data } = useQuery({ queryKey: ['meta', 'timezones'], queryFn: api.meta.timezones, staleTime: Infinity });
  const zones = data ?? [String(props.value ?? props.defaultValue ?? 'America/Halifax')];
  const canadian = zones.slice(0, 9);
  const rest = zones.slice(9);
  return (
    <Select ref={ref} {...props}>
      <optgroup label="Canada">
        {canadian.map((z) => <option key={z} value={z}>{label(z)}</option>)}
      </optgroup>
      {rest.length > 0 && (
        <optgroup label="Everywhere else">
          {rest.map((z) => <option key={z} value={z}>{label(z)}</option>)}
        </optgroup>
      )}
    </Select>
  );
});
TimezoneSelect.displayName = 'TimezoneSelect';
