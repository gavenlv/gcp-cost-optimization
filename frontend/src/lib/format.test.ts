import { describe, expect, it } from 'vitest';
import {
  compactMoney,
  dateLabel,
  environmentLabel,
  humanize,
  modelLabel,
  money,
  number,
  percent,
  periodLabel,
  prettyNumber,
  rangeLabel,
  regionLabel,
  relativeDays,
  shortDate,
  signedMoney,
  signedPercent,
  truncate,
} from '../lib/format';

describe('format helpers', () => {
  it('formats full and precise US dollar amounts', () => {
    expect(money(1234)).toBe('$1,234');
    expect(money(12.5, true)).toBe('$12.50');
    expect(money(Number.NaN)).toBe('—');
    expect(money(Number.POSITIVE_INFINITY)).toBe('—');
  });

  it('compacts large amounts', () => {
    expect(compactMoney(1_500_000)).toBe('$1.5M');
    expect(compactMoney(12_000_000)).toBe('$12M');
    expect(compactMoney(12_000)).toBe('$12k');
    expect(compactMoney(1_500)).toBe('$1.5k');
    expect(compactMoney(900)).toBe('$900');
    expect(compactMoney(Number.NaN)).toBe('—');
  });

  it('adds explicit signs', () => {
    expect(signedMoney(50)).toBe('+$50');
    expect(signedMoney(-50)).toBe('−$50');
    expect(signedMoney(0)).toBe('$0');
    expect(signedPercent(2.345)).toBe('+2.3%');
    expect(signedPercent(-2.345)).toBe('-2.3%');
  });

  it('formats plain numbers and percentages', () => {
    expect(number(1234.5)).toBe('1,235');
    expect(number(1234.5, 2)).toBe('1,234.50');
    expect(percent(12.345)).toBe('12.3%');
    expect(percent(12.345, 0)).toBe('12%');
    expect(prettyNumber(1_234_567)).toBe('1,234,567');
  });

  it('formats dates and ranges', () => {
    expect(dateLabel('2026-11-28')).toBe('28 Nov 2026');
    expect(shortDate('2026-11-28')).toBe('28 Nov');
    expect(rangeLabel('2026-11-01', '2026-11-28')).toBe('1–28 Nov 2026');
    expect(rangeLabel('2026-10-01', '2026-11-28')).toBe('1 Oct – 28 Nov 2026');
    expect(rangeLabel('2025-10-01', '2026-11-28')).toBe('1 Oct 2025 – 28 Nov 2026');
    expect(dateLabel('not-a-date')).toBe('not-a-date');
    expect(shortDate('not-a-date')).toBe('not-a-date');
  });

  it('labels periods by granularity', () => {
    expect(periodLabel('2026-11', 'month')).toBe('Nov 2026');
    expect(periodLabel('2026-W48', 'week')).toBe('W48 2026');
    expect(periodLabel('2026-11-28', 'day')).toBe('28 Nov');
    expect(periodLabel('', 'day')).toBe('');
    expect(periodLabel('broken', 'month')).toBe('broken');
  });

  it('describes relative recency', () => {
    expect(relativeDays('2026-11-28', '2026-11-28')).toBe('today');
    expect(relativeDays('2026-11-27', '2026-11-28')).toBe('yesterday');
    expect(relativeDays('2026-11-25', '2026-11-28')).toBe('3 days ago');
    expect(relativeDays('2026-11-29', '2026-11-28')).toBe('today');
  });

  it('humanises identifiers and labels domain values', () => {
    expect(humanize('pre-prod_validation')).toBe('Pre Prod Validation');
    expect(humanize('')).toBe('');
    expect(modelLabel('on-demand')).toBe('On-demand');
    expect(modelLabel('commit-1y')).toBe('Committed · 1y');
    expect(modelLabel('commit-3y')).toBe('Committed · 3y');
    expect(modelLabel('spot')).toBe('Spot');
    expect(modelLabel('sustained')).toBe('Sustained use');
    expect(modelLabel('autopilot')).toBe('GKE Autopilot');
    expect(modelLabel('edition')).toBe('BQ editions');
    expect(modelLabel('mystery-model')).toBe('Mystery Model');
    expect(environmentLabel('production')).toBe('Production');
    expect(environmentLabel('staging')).toBe('Staging');
    expect(regionLabel('eu-west2')).toBe('London (eu-west2)');
    expect(regionLabel('eu-west1')).toBe('Belgium (eu-west1)');
    expect(regionLabel('EU')).toBe('EU multi-region');
    expect(regionLabel('global')).toBe('Global');
    expect(regionLabel('us-central1')).toBe('us-central1');
  });

  it('truncates long values', () => {
    expect(truncate('abcdef', 4)).toBe('abc…');
    expect(truncate('abc')).toBe('abc');
    expect(truncate('x'.repeat(60))).toHaveLength(42);
  });
});
