import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Target } from 'lucide-react';
import { Drawer } from './Drawer';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  Delta,
  Divider,
  EmptyState,
  FieldLabel,
  InlineStat,
  KpiCard,
  LoadingPanel,
  PageHeader,
  Progress,
  Segmented,
  UtilBar,
  buttonClass,
  statusTone,
  utilTone,
} from './ui';

describe('ui primitives', () => {
  it('maps statuses and utilisation bands to tones', () => {
    expect(statusTone('open')).toBe('blue');
    expect(statusTone('accepted')).toBe('green');
    expect(statusTone('implemented')).toBe('teal');
    expect(statusTone('dismissed')).toBe('slate');
    expect(statusTone('over')).toBe('red');
    expect(statusTone('at-risk')).toBe('amber');
    expect(statusTone('on-track')).toBe('green');
    expect(statusTone('production')).toBe('blue');
    expect(statusTone('staging')).toBe('violet');
    expect(statusTone('development')).toBe('amber');
    expect(statusTone('test')).toBe('slate');
    expect(statusTone('unknown')).toBe('slate');

    expect(utilTone(null)).toBe('slate');
    expect(utilTone(4)).toBe('red');
    expect(utilTone(20)).toBe('amber');
    expect(utilTone(40)).toBe('green');
    expect(utilTone(80)).toBe('blue');
  });

  it('renders deltas with direction and suffix', () => {
    const { rerender } = render(<Delta value={12.34} />);
    expect(screen.getByText('+12.3%')).toBeInTheDocument();
    expect(screen.getByText('vs previous period')).toBeInTheDocument();

    rerender(<Delta value={-4.2} suffix="vs last week" />);
    expect(screen.getByText('-4.2%')).toBeInTheDocument();
    expect(screen.getByText('vs last week')).toBeInTheDocument();

    rerender(<Delta value={0} />);
    expect(screen.getByText('flat')).toBeInTheDocument();
  });

  it('renders badges, cards and headers', () => {
    render(
      <Card className="custom">
        <CardHeader title="Spend" subtitle="Net of credits" actions={<Badge tone="green">live</Badge>} />
      </Card>,
    );

    expect(screen.getByText('Spend')).toBeInTheDocument();
    expect(screen.getByText('Net of credits')).toBeInTheDocument();
    expect(screen.getByText('live')).toHaveClass('bg-emerald-50');
  });

  it('renders page headers with optional eyebrow', () => {
    render(<PageHeader eyebrow="Monitor" title="Overview" description="All projects" />);
    expect(screen.getByRole('heading', { name: 'Overview' })).toBeInTheDocument();
    expect(screen.getByText('Monitor')).toBeInTheDocument();
    expect(screen.getByText('All projects')).toBeInTheDocument();
  });

  it('emits segmented selections', async () => {
    const onChange = vi.fn();
    render(
      <Segmented
        options={[
          { value: 'daily', label: 'Daily' },
          { value: 'monthly', label: 'Monthly' },
        ]}
        value="daily"
        onChange={onChange}
      />,
    );

    await userEvent.click(screen.getByRole('button', { name: 'Monthly' }));
    expect(onChange).toHaveBeenCalledWith('monthly');
  });

  it('clamps progress widths', () => {
    const { container, rerender } = render(<Progress value={150} />);
    expect(container.querySelector('.bg-blue-500')).toHaveStyle({ width: '100%' });

    rerender(<Progress value={-20} tone="red" />);
    expect(container.querySelector('.bg-rose-500')).toHaveStyle({ width: '0%' });
  });

  it('renders utilisation bars and empty values', () => {
    const { rerender } = render(<UtilBar value={42.4} />);
    expect(screen.getByText('42%')).toBeInTheDocument();

    rerender(<UtilBar value={null} />);
    expect(screen.getByText('—')).toBeInTheDocument();
  });

  it('renders KPI cards with a delta footer', () => {
    render(
      <KpiCard label="Net spend" value="$99,465" icon={Target} accent="green" delta={9.45} deltaSuffix="vs prior" />,
    );

    expect(screen.getByText('Net spend')).toBeInTheDocument();
    expect(screen.getByText('$99,465')).toBeInTheDocument();
    expect(screen.getByText('+9.4%')).toBeInTheDocument();
    expect(screen.getByText('vs prior')).toBeInTheDocument();
  });

  it('renders loading, empty and inline blocks', () => {
    render(
      <>
        <LoadingPanel label="Aggregating" height={120} />
        <EmptyState icon={Target} title="Nothing here" description="Try another filter" />
        <FieldLabel>Period</FieldLabel>
        <InlineStat label="Total" value="$1,000" />
        <Divider />
      </>,
    );

    expect(screen.getByText('Aggregating')).toBeInTheDocument();
    expect(screen.getByText('Nothing here')).toBeInTheDocument();
    expect(screen.getByText('Try another filter')).toBeInTheDocument();
    expect(screen.getByText('Period')).toBeInTheDocument();
    expect(screen.getByText('Total')).toBeInTheDocument();
    expect(screen.getByText('$1,000')).toBeInTheDocument();
  });

  it('composes button classes for every variant', () => {
    expect(buttonClass('primary', 'md')).toContain('bg-ink');
    expect(buttonClass('danger')).toContain('bg-rose-600');
    expect(buttonClass('ghost', 'xs')).toContain('text-muted');
    render(<Button variant="success">Apply</Button>);
    expect(screen.getByRole('button', { name: 'Apply' })).toHaveClass('bg-emerald-600');
  });
});

describe('drawer', () => {
  it('renders nothing while closed', () => {
    const { container } = render(
      <Drawer open={false} onClose={vi.fn()} title="Hidden">
        body
      </Drawer>,
    );
    expect(container).toBeEmptyDOMElement();
  });

  it('closes on escape, backdrop and the close button', async () => {
    const onClose = vi.fn();
    const { rerender } = render(
      <Drawer open onClose={onClose} title="Opportunity" footer={<Button>Accept</Button>}>
        Evidence
      </Drawer>,
    );

    expect(screen.getByText('Opportunity')).toBeInTheDocument();
    expect(screen.getByText('Evidence')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Accept' })).toBeInTheDocument();

    await userEvent.keyboard('{Escape}');
    expect(onClose).toHaveBeenCalledTimes(1);

    await userEvent.click(screen.getAllByRole('button')[0]);
    expect(onClose).toHaveBeenCalledTimes(2);

    rerender(
      <Drawer open onClose={onClose} title="Opportunity">
        Evidence
      </Drawer>,
    );
    const backdrop = document.querySelector('.bg-slate-950\\/35') as HTMLElement;
    await userEvent.click(backdrop);
    expect(onClose).toHaveBeenCalledTimes(3);
  });
});
