'use client';

import { chartSeries } from '@pocketwise/design-tokens';
import { formatDate, type Forecast } from '@pocketwise/types';
import { useState, type KeyboardEvent, type MouseEvent } from 'react';
import { ChartFrame, compactMoney, niceMax, Tooltip, useWidth } from '@/components/reports/charts';
import { money } from '@/lib/format';

const LINE = chartSeries[0];
const th = 'border-b border-border px-3 py-2 text-left font-medium';
const td = 'border-b border-border px-3 py-2 tabular-nums';

/**
 * Projected balance day by day. One series, so no legend; the lowest point is labelled directly. The plot is a
 * single tab stop: arrow keys move day by day, Home/End jump to the ends.
 */
export function ForecastChart({ forecast, locale }: { forecast: Forecast; locale: string }) {
  const { ref, width } = useWidth<HTMLDivElement>();
  const [active, setActive] = useState<number | null>(null);
  const days = forecast.days;
  const values = days.map((d) => Number(d.balance));
  const n = days.length;
  const height = 260;
  const pad = { top: 20, right: 16, bottom: 28, left: 60 };
  const plotW = width - pad.left - pad.right;
  const plotH = height - pad.top - pad.bottom;
  const hi = niceMax(Math.max(...values, 0));
  const minV = Math.min(...values, 0);
  const lo = minV < 0 ? -niceMax(-minV) : 0;
  const x = (i: number) => pad.left + (n <= 1 ? plotW / 2 : (i / (n - 1)) * plotW);
  const y = (v: number) => pad.top + plotH - ((v - lo) / (hi - lo)) * plotH;
  const fmt = (v: string) => money(v, forecast.currency, locale);
  const label = (d: string) => formatDate(d, locale, { weekday: 'short', month: 'short', day: 'numeric' });
  const lowest = forecast.lowestDate ? days.findIndex((d) => d.date === forecast.lowestDate) : -1;
  const line = values.map((v, i) => `${x(i)},${y(v)}`).join(' ');
  const area = `${x(0)},${y(Math.max(lo, 0))} ${line} ${x(n - 1)},${y(Math.max(lo, 0))}`;
  const ticks = lo < 0 ? [lo, 0, hi / 2, hi] : [0, hi / 2, hi];
  const dateTicks = n > 1 ? [0, Math.round((n - 1) / 3), Math.round((2 * (n - 1)) / 3), n - 1] : [0];

  const pick = (e: MouseEvent<SVGRectElement>) => {
    const box = e.currentTarget.getBoundingClientRect();
    const ratio = (e.clientX - box.left) / box.width;
    setActive(Math.max(0, Math.min(n - 1, Math.round(ratio * (n - 1)))));
  };
  const keys = (e: KeyboardEvent<SVGRectElement>) => {
    const step = { ArrowRight: 1, ArrowLeft: -1, ArrowUp: 7, ArrowDown: -7 }[e.key];
    if (step !== undefined) {
      e.preventDefault();
      setActive((a) => Math.max(0, Math.min(n - 1, (a ?? 0) + step)));
    } else if (e.key === 'Home' || e.key === 'End') {
      e.preventDefault();
      setActive(e.key === 'Home' ? 0 : n - 1);
    }
  };
  const day = active !== null ? days[active] : undefined;

  return (
    <ChartFrame
      title="Your projected balance"
      summary={
        forecast.lowestBalance && forecast.lowestDate
          ? `Over the next ${n - 1} days your balance is lowest on ${label(forecast.lowestDate)}, at ${fmt(forecast.lowestBalance)}.`
          : ''
      }
      table={
        <table className="w-full min-w-[480px] text-sm">
          <caption className="sr-only">Projected balance by day</caption>
          <thead>
            <tr>
              <th scope="col" className={th}>Day</th>
              <th scope="col" className={th}>What happens</th>
              <th scope="col" className={th}>Balance at end of day</th>
            </tr>
          </thead>
          <tbody>
            {days.filter((d, i) => i === 0 || d.events.length > 0 || i === n - 1).map((d) => (
              <tr key={d.date}>
                <th scope="row" className={`${td} text-left font-normal`}>{label(d.date)}</th>
                <td className={td}>{d.events.map((e) => `${e.label} ${fmt(e.amount)}`).join(', ') || '—'}</td>
                <td className={td}>{fmt(d.balance)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      }
    >
      <div ref={ref} className="relative" onMouseLeave={() => setActive(null)}>
        <svg width={width} height={height}>
          {ticks.map((t) => (
            <g key={t}>
              <line x1={pad.left} x2={width - pad.right} y1={y(t)} y2={y(t)}
                stroke={t === 0 ? 'var(--color-text-secondary)' : 'var(--color-border)'} strokeWidth={1} strokeDasharray={t === 0 && lo < 0 ? '4 3' : undefined} />
              <text x={pad.left - 8} y={y(t)} dy="0.32em" textAnchor="end" fontSize={12} fill="var(--color-text-secondary)">
                {compactMoney(t, forecast.currency, locale)}
              </text>
            </g>
          ))}
          {dateTicks.map((i, k) => (
            <text key={i} x={x(i)} y={height - 8} fontSize={12} fill="var(--color-text-secondary)"
              textAnchor={k === 0 ? 'start' : k === dateTicks.length - 1 ? 'end' : 'middle'}>
              {i === 0 ? 'Today' : formatDate(days[i]!.date, locale)}
            </text>
          ))}
          <polygon points={area} fill={LINE} fillOpacity={0.1} />
          <polyline points={line} fill="none" stroke={LINE} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
          {lowest >= 0 && (
            <g>
              <circle cx={x(lowest)} cy={y(values[lowest]!)} r={5} fill={LINE} stroke="var(--color-surface)" strokeWidth={2} />
              <text x={x(lowest)} y={y(values[lowest]!) + (y(values[lowest]!) > pad.top + plotH - 24 ? -12 : 20)}
                textAnchor={lowest < n * 0.2 ? 'start' : lowest > n * 0.8 ? 'end' : 'middle'} fontSize={12} fill="var(--color-text-primary)">
                Lowest {fmt(String(values[lowest]))}
              </text>
            </g>
          )}
          {active !== null && (
            <g>
              <line x1={x(active)} x2={x(active)} y1={pad.top} y2={pad.top + plotH} stroke="var(--color-text-secondary)" strokeWidth={1} strokeDasharray="3 3" />
              <circle cx={x(active)} cy={y(values[active]!)} r={5} fill={LINE} stroke="var(--color-surface)" strokeWidth={2} />
            </g>
          )}
          <rect
            x={pad.left - 8} y={pad.top} width={plotW + 16} height={plotH} fill="transparent" tabIndex={0} role="img"
            aria-label={`Projected balance chart. ${day ? `${label(day.date)}: ${fmt(day.balance)}.` : 'Use the arrow keys to move day by day, or Show as table.'}`}
            onMouseMove={pick} onFocus={() => setActive((a) => a ?? 0)} onBlur={() => setActive(null)} onKeyDown={keys}
            className="outline-none focus-visible:stroke-[var(--color-focus-ring)] focus-visible:stroke-2"
          />
        </svg>
        {day && active !== null && (
          <Tooltip x={x(active)} y={0} width={width}>
            <p className="font-medium">{label(day.date)}</p>
            <p className="tabular-nums">{fmt(day.balance)} at end of day</p>
            {day.events.slice(0, 4).map((e, i) => (
              <p key={i} className="flex justify-between gap-2 text-text-secondary">
                <span className="truncate">{e.label}</span><span className="tabular-nums">{fmt(e.amount)}</span>
              </p>
            ))}
            {day.events.length > 4 && <p className="text-text-secondary">+{day.events.length - 4} more</p>}
          </Tooltip>
        )}
      </div>
    </ChartFrame>
  );
}
