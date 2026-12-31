'use client';

import { chartRoles, chartSeries } from '@pocketwise/design-tokens';
import { monthLabel, type CategorySpend, type CategoryTrend, type MonthTotals } from '@pocketwise/types';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { money } from '@/lib/format';
import { cn } from '@/lib/utils';

/**
 * Accessible charts without a chart library: every chart has a title, a text summary, a legend or direct labels,
 * a hover/focus tooltip and a "Show as table" view with the same numbers.
 */

export function useWidth<T extends HTMLElement>() {
  const ref = useRef<T>(null);
  const [width, setWidth] = useState(640);
  useEffect(() => {
    const el = ref.current;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const ro = new ResizeObserver(([entry]) => setWidth(Math.max(280, Math.round(entry!.contentRect.width))));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);
  return { ref, width };
}

/** Round "nice" upper bound for an axis. */
export function niceMax(value: number): number {
  if (value <= 0) return 100;
  const exp = Math.pow(10, Math.floor(Math.log10(value)));
  for (const step of [1, 2, 2.5, 5, 10]) if (value <= step * exp) return step * exp;
  return 10 * exp;
}

export function compactMoney(value: number, currency: string, locale: string) {
  return new Intl.NumberFormat(locale, { style: 'currency', currency, notation: 'compact', maximumFractionDigits: 1 }).format(value);
}

/** Bar with 4px rounded data-end, anchored square to the baseline. */
function barPath(x: number, y: number, w: number, h: number) {
  if (h <= 0) return '';
  const r = Math.min(4, w / 2, h);
  return `M${x},${y + h}V${y + r}Q${x},${y} ${x + r},${y}H${x + w - r}Q${x + w},${y} ${x + w},${y + r}V${y + h}Z`;
}

export function ChartFrame({ title, summary, table, children, legend }: {
  title: string;
  summary: ReactNode;
  table: ReactNode;
  legend?: ReactNode;
  children: ReactNode;
}) {
  const [asTable, setAsTable] = useState(false);
  return (
    <figure className="flex flex-col gap-3">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <figcaption className="flex flex-col gap-1">
          <span className="font-semibold">{title}</span>
          <span className="text-sm text-text-secondary">{summary}</span>
        </figcaption>
        <button
          type="button"
          aria-pressed={asTable}
          onClick={() => setAsTable((t) => !t)}
          className="min-h-11 rounded-md px-3 text-sm font-medium text-primary underline-offset-4 hover:underline"
        >
          {asTable ? 'Show as chart' : 'Show as table'}
        </button>
      </div>
      {legend && !asTable && legend}
      {asTable ? <div className="overflow-x-auto">{table}</div> : children}
    </figure>
  );
}

function Legend({ items }: { items: { label: string; color: string }[] }) {
  return (
    <ul className="flex flex-wrap gap-x-4 gap-y-1 text-sm" aria-label="Legend">
      {items.map((i) => (
        <li key={i.label} className="flex items-center gap-2">
          <span aria-hidden className="h-3 w-3 rounded-sm" style={{ backgroundColor: i.color }} />
          {i.label}
        </li>
      ))}
    </ul>
  );
}

export function Tooltip({ x, y, width, children }: { x: number; y: number; width: number; children: ReactNode }) {
  const left = Math.min(Math.max(8, x - 90), width - 188);
  return (
    <div
      role="status"
      className="pointer-events-none absolute z-10 w-[180px] rounded-md border border-border bg-surface p-3 text-sm shadow-raised"
      style={{ left, top: Math.max(0, y) }}
    >
      {children}
    </div>
  );
}

const th = 'border-b border-border px-3 py-2 text-left font-medium';
const td = 'border-b border-border px-3 py-2 tabular-nums';

// ---- Income vs spending ---------------------------------------------------------------------------

export function IncomeSpendingChart({ months, currency, locale }: { months: MonthTotals[]; currency: string; locale: string }) {
  const { ref, width } = useWidth<HTMLDivElement>();
  const [active, setActive] = useState<number | null>(null);
  const height = 252;
  const pad = { top: 12, right: 8, bottom: 40, left: 56 };
  const plotW = width - pad.left - pad.right;
  const plotH = height - pad.top - pad.bottom;
  const max = niceMax(Math.max(...months.flatMap((m) => [Number(m.income), Number(m.spent)])));
  const y = (v: number) => pad.top + plotH - (v / max) * plotH;
  const groupW = plotW / months.length;
  const barW = Math.max(4, Math.min(28, (groupW - 10) / 2));
  const ticks = [0, max / 2, max];
  const fmt = (v: string) => money(v, currency, locale);
  const label = (m: MonthTotals) => `${monthLabel(m.month, locale, true)}${m.partial ? ' (so far)' : ''}`;

  const totalIncome = months.reduce((s, m) => s + Number(m.income), 0);
  const totalSpent = months.reduce((s, m) => s + Number(m.spent), 0);

  return (
    <ChartFrame
      title="Income and spending by month"
      summary={`Over ${months.length} months: ${fmt(totalIncome.toFixed(2))} in, ${fmt(totalSpent.toFixed(2))} spent.`}
      legend={<Legend items={[{ label: 'Income', color: chartRoles.income }, { label: 'Spending', color: chartRoles.spending }]} />}
      table={
        <table className="w-full min-w-[420px] text-sm">
          <caption className="sr-only">Income and spending by month</caption>
          <thead>
            <tr><th scope="col" className={th}>Month</th><th scope="col" className={th}>Income</th><th scope="col" className={th}>Spending</th><th scope="col" className={th}>Difference</th></tr>
          </thead>
          <tbody>
            {months.map((m) => (
              <tr key={m.month}>
                <th scope="row" className={cn(td, 'text-left font-normal')}>{label(m)}</th>
                <td className={td}>{fmt(m.income)}</td><td className={td}>{fmt(m.spent)}</td><td className={td}>{fmt(m.net)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      }
    >
      <div ref={ref} className="relative" onMouseLeave={() => setActive(null)}>
        <svg width={width} height={height} role="img" aria-label="Bar chart of income and spending by month. Use Show as table for the numbers.">
          {ticks.map((t) => (
            <g key={t}>
              <line x1={pad.left} x2={width - pad.right} y1={y(t)} y2={y(t)} stroke="var(--color-border)" strokeWidth={1} />
              <text x={pad.left - 8} y={y(t)} dy="0.32em" textAnchor="end" fontSize={12} fill="var(--color-text-secondary)">
                {compactMoney(t, currency, locale)}
              </text>
            </g>
          ))}
          {months.map((m, i) => {
            const gx = pad.left + i * groupW;
            const cx = gx + groupW / 2;
            const inc = Number(m.income);
            const sp = Number(m.spent);
            return (
              <g key={m.month}>
                {active === i && <rect x={gx + 2} y={pad.top} width={groupW - 4} height={plotH} rx={6} fill="var(--color-primary-light)" opacity={0.5} />}
                <path d={barPath(cx - barW - 1, y(inc), barW, y(0) - y(inc))} fill={chartRoles.income} />
                <path d={barPath(cx + 1, y(sp), barW, y(0) - y(sp))} fill={chartRoles.spending} />
                <text x={cx} y={height - 22} textAnchor="middle" fontSize={12} fill="var(--color-text-secondary)">
                  {monthLabel(m.month, locale)}
                  {m.partial && <tspan x={cx} dy={14}>so far</tspan>}
                </text>
                {/* Hit target: the whole month column, larger than the bars. */}
                <rect
                  x={gx} y={pad.top} width={groupW} height={plotH + pad.bottom} fill="transparent"
                  tabIndex={0}
                  aria-label={`${label(m)}: income ${fmt(m.income)}, spending ${fmt(m.spent)}`}
                  onMouseEnter={() => setActive(i)} onFocus={() => setActive(i)} onBlur={() => setActive(null)}
                  className="outline-none focus-visible:stroke-[var(--color-focus-ring)] focus-visible:stroke-2"
                />
              </g>
            );
          })}
        </svg>
        {active !== null && months[active] && (
          <Tooltip x={pad.left + active * groupW + groupW / 2} y={0} width={width}>
            <p className="font-medium">{label(months[active])}</p>
            <p className="flex justify-between"><span>Income</span><span className="tabular-nums">{fmt(months[active].income)}</span></p>
            <p className="flex justify-between"><span>Spending</span><span className="tabular-nums">{fmt(months[active].spent)}</span></p>
            <p className="flex justify-between border-t border-border pt-1"><span>Difference</span><span className="tabular-nums">{fmt(months[active].net)}</span></p>
          </Tooltip>
        )}
      </div>
    </ChartFrame>
  );
}

// ---- Spending by category (one series: brand colour, labels on every bar) ---------------------------

export function CategoryBreakdown({ categories, currency, locale, monthName }: {
  categories: CategorySpend[]; currency: string; locale: string; monthName: string;
}) {
  const max = Math.max(...categories.map((c) => Number(c.amount)), 0);
  const fmt = (v: string) => money(v, currency, locale);
  const top = categories[0];
  return (
    <ChartFrame
      title={`Spending by category, ${monthName}`}
      summary={top ? `${top.name} was the largest at ${fmt(top.amount)} (${top.percent}%).` : 'No spending yet.'}
      table={
        <table className="w-full min-w-[360px] text-sm">
          <caption className="sr-only">Spending by category</caption>
          <thead><tr><th scope="col" className={th}>Category</th><th scope="col" className={th}>Spent</th><th scope="col" className={th}>Share</th></tr></thead>
          <tbody>
            {categories.map((c) => (
              <tr key={c.categoryId ?? 'none'}>
                <th scope="row" className={cn(td, 'text-left font-normal')}>{c.name}</th>
                <td className={td}>{fmt(c.amount)}</td><td className={td}>{c.percent}%</td>
              </tr>
            ))}
          </tbody>
        </table>
      }
    >
      <ul className="flex flex-col gap-3" aria-label="Spending by category">
        {categories.map((c) => (
          <li key={c.categoryId ?? 'none'} className="flex flex-col gap-1">
            <div className="flex justify-between gap-3 text-sm">
              <span>{c.name}</span>
              <span className="tabular-nums text-text-secondary">
                <span className="font-medium text-text-primary">{fmt(c.amount)}</span> · {c.percent}%
              </span>
            </div>
            <div className="h-1.5 rounded-full bg-text-primary/[0.05]" aria-hidden>
              <div className="h-1.5 rounded-full bg-primary" style={{ width: `${max > 0 ? Math.max(2, (Number(c.amount) / max) * 100) : 0}%` }} />
            </div>
          </li>
        ))}
      </ul>
    </ChartFrame>
  );
}

/** Spreads end-of-line labels at least 16px apart, kept between `min` and `max` (pushed up from the bottom). */
export function spreadLabels<T extends { y: number }>(labels: T[], min: number, max: number, gap = 16): T[] {
  const out = labels.map((l) => ({ ...l })).sort((a, b) => a.y - b.y);
  for (let i = 1; i < out.length; i++) if (out[i]!.y - out[i - 1]!.y < gap) out[i]!.y = out[i - 1]!.y + gap;
  if (out.length && out[out.length - 1]!.y > max) out[out.length - 1]!.y = max;
  for (let i = out.length - 2; i >= 0; i--) if (out[i + 1]!.y - out[i]!.y < gap) out[i]!.y = out[i + 1]!.y - gap;
  if (out.length && out[0]!.y < min) out[0]!.y = min;
  return out;
}

// ---- Category trends (≤ 5 lines, fixed slot order, named at the line ends) ---------------------------

export function TrendChart({ trends, months, currency, locale }: {
  trends: CategoryTrend[]; months: MonthTotals[]; currency: string; locale: string;
}) {
  const { ref, width } = useWidth<HTMLDivElement>();
  const [active, setActive] = useState<number | null>(null);
  const series = trends.slice(0, chartSeries.length).map((t, i) => ({ ...t, stroke: chartSeries[i]! }));
  const height = 240;
  const pad = { top: 12, right: 112, bottom: 28, left: 56 };
  const plotW = width - pad.left - pad.right;
  const plotH = height - pad.top - pad.bottom;
  const max = niceMax(Math.max(...series.flatMap((s) => s.amounts.map(Number)), 0));
  const n = months.length;
  const x = (i: number) => pad.left + (n === 1 ? plotW / 2 : (i / (n - 1)) * plotW);
  const y = (v: number) => pad.top + plotH - (v / max) * plotH;
  const fmt = (v: string) => money(v, currency, locale);

  const ends = spreadLabels(
    series.map((s) => ({ name: s.name, y: y(Number(s.amounts[n - 1] ?? 0)) })),
    pad.top + 6,
    pad.top + plotH,
  );

  return (
    <ChartFrame
      title="How your biggest categories changed"
      summary={`Monthly spending in your ${series.length} largest categories over ${n} months.`}
      legend={<Legend items={series.map((s) => ({ label: s.name, color: s.stroke }))} />}
      table={
        <table className="w-full min-w-[480px] text-sm">
          <caption className="sr-only">Monthly spending by category</caption>
          <thead>
            <tr><th scope="col" className={th}>Category</th>{months.map((m) => <th key={m.month} scope="col" className={th}>{monthLabel(m.month, locale)}</th>)}</tr>
          </thead>
          <tbody>
            {series.map((s) => (
              <tr key={s.categoryId ?? 'none'}>
                <th scope="row" className={cn(td, 'text-left font-normal')}>{s.name}</th>
                {s.amounts.map((a, i) => <td key={i} className={td}>{fmt(a)}</td>)}
              </tr>
            ))}
          </tbody>
        </table>
      }
    >
      <div ref={ref} className="relative" onMouseLeave={() => setActive(null)}>
        <svg width={width} height={height} role="img" aria-label="Line chart of monthly spending in your largest categories. Use Show as table for the numbers.">
          {[0, max / 2, max].map((t) => (
            <g key={t}>
              <line x1={pad.left} x2={width - pad.right} y1={y(t)} y2={y(t)} stroke="var(--color-border)" strokeWidth={1} />
              <text x={pad.left - 8} y={y(t)} dy="0.32em" textAnchor="end" fontSize={12} fill="var(--color-text-secondary)">{compactMoney(t, currency, locale)}</text>
            </g>
          ))}
          {months.map((m, i) => (
            <text key={m.month} x={x(i)} y={height - 8} textAnchor="middle" fontSize={12} fill="var(--color-text-secondary)">{monthLabel(m.month, locale)}</text>
          ))}
          {active !== null && <line x1={x(active)} x2={x(active)} y1={pad.top} y2={pad.top + plotH} stroke="var(--color-text-secondary)" strokeWidth={1} strokeDasharray="3 3" />}
          {series.map((s) => (
            <g key={s.categoryId ?? 'none'}>
              <polyline fill="none" stroke={s.stroke} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round"
                points={s.amounts.map((a, i) => `${x(i)},${y(Number(a))}`).join(' ')} />
              {s.amounts.map((a, i) => (
                <circle key={i} cx={x(i)} cy={y(Number(a))} r={active === i ? 5 : 4} fill={s.stroke} stroke="var(--color-surface)" strokeWidth={2} />
              ))}
            </g>
          ))}
          {ends.map((e) => (
            <text key={e.name} x={width - pad.right + 10} y={e.y} dy="0.32em" fontSize={12} fill="var(--color-text-primary)">
              {e.name.length > 14 ? `${e.name.slice(0, 13)}…` : e.name}
            </text>
          ))}
          {months.map((m, i) => (
            <rect key={m.month} x={x(i) - plotW / Math.max(1, n - 1) / 2} y={pad.top} width={plotW / Math.max(1, n - 1)} height={plotH}
              fill="transparent" tabIndex={0}
              aria-label={`${monthLabel(m.month, locale, true)}: ${series.map((s) => `${s.name} ${fmt(s.amounts[i] ?? '0')}`).join(', ')}`}
              onMouseEnter={() => setActive(i)} onFocus={() => setActive(i)} onBlur={() => setActive(null)}
              className="outline-none focus-visible:stroke-[var(--color-focus-ring)] focus-visible:stroke-2" />
          ))}
        </svg>
        {active !== null && months[active] && (
          <Tooltip x={x(active)} y={0} width={width}>
            <p className="font-medium">{monthLabel(months[active].month, locale, true)}</p>
            {series.map((s) => (
              <p key={s.categoryId ?? 'none'} className="flex items-center justify-between gap-2">
                <span className="flex items-center gap-2 truncate"><span aria-hidden className="h-2 w-2 shrink-0 rounded-full" style={{ backgroundColor: s.stroke }} />{s.name}</span>
                <span className="tabular-nums">{fmt(s.amounts[active] ?? '0')}</span>
              </p>
            ))}
          </Tooltip>
        )}
      </div>
    </ChartFrame>
  );
}
