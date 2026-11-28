import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { DateRangePicker, MultiSelect, SearchInput, Select } from './Select';

const options = [
  { value: 'a', label: 'Alpha' },
  { value: 'b', label: 'Beta' },
];

describe('multi select', () => {
  it('toggles options and exposes bulk actions', async () => {
    const onChange = vi.fn();
    const { rerender } = render(
      <MultiSelect options={options} selected={[]} onChange={onChange} placeholder="Projects" />,
    );

    expect(screen.getByRole('button', { name: /Projects/ })).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: /Projects/ }));
    await userEvent.click(screen.getByRole('button', { name: 'Alpha' }));
    expect(onChange).toHaveBeenCalledWith(['a']);

    rerender(<MultiSelect options={options} selected={['a']} onChange={onChange} placeholder="Projects" />);
    expect(screen.getByText('1')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Select all' }));
    expect(onChange).toHaveBeenCalledWith(['a', 'b']);

    await userEvent.click(screen.getByRole('button', { name: 'Clear' }));
    expect(onChange).toHaveBeenCalledWith([]);
  });

  it('filters long option lists and reports no matches', async () => {
    const many = Array.from({ length: 10 }, (_, index) => ({
      value: `option-${index}`,
      label: `Option ${index}`,
    }));
    render(<MultiSelect options={many} selected={[]} onChange={vi.fn()} placeholder="Services" searchable />);

    await userEvent.click(screen.getByRole('button', { name: /Services/ }));
    const search = screen.getByPlaceholderText('Filter options');
    await userEvent.type(search, 'Option 1');
    expect(screen.getByRole('button', { name: 'Option 1' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Option 2' })).not.toBeInTheDocument();

    await userEvent.clear(search);
    await userEvent.type(search, 'no-such-option');
    expect(screen.getByText('No matches')).toBeInTheDocument();
  });

  it('closes when clicking outside', async () => {
    render(<MultiSelect options={options} selected={[]} onChange={vi.fn()} placeholder="Projects" />);
    await userEvent.click(screen.getByRole('button', { name: /Projects/ }));
    expect(screen.getByRole('button', { name: 'Alpha' })).toBeInTheDocument();

    fireEvent.mouseDown(document.body);
    expect(screen.queryByRole('button', { name: 'Alpha' })).not.toBeInTheDocument();
  });
});

describe('single select', () => {
  it('emits the selected option', async () => {
    const onChange = vi.fn();
    render(<Select value="a" onChange={onChange} options={options} />);

    await userEvent.selectOptions(screen.getByRole('combobox'), 'b');
    expect(onChange).toHaveBeenCalledWith('b');
  });
});

describe('date range picker', () => {
  it('applies quick ranges and custom dates with clamping', async () => {
    const onChange = vi.fn();
    const { container } = render(
      <DateRangePicker from="2026-11-01" to="2026-11-28" min="2025-10-01" max="2026-11-28"
        onChange={onChange} />,
    );

    expect(screen.getByRole('button', { name: /1–28 Nov 2026/ })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /1–28 Nov 2026/ }));

    await userEvent.click(screen.getByRole('button', { name: 'Last 7 days' }));
    expect(onChange).toHaveBeenCalledWith('2026-11-22', '2026-11-28');

    await userEvent.click(screen.getByRole('button', { name: /1–28 Nov 2026/ }));
    const [fromInput, toInput] = Array.from(container.querySelectorAll('input[type="date"]')) as HTMLInputElement[];
    fireEvent.change(fromInput, { target: { value: '2026-11-10' } });
    expect(onChange).toHaveBeenCalledWith('2026-11-10', '2026-11-28');

    fireEvent.change(toInput, { target: { value: '2026-11-20' } });
    expect(onChange).toHaveBeenCalledWith('2026-11-01', '2026-11-20');

    fireEvent.change(fromInput, { target: { value: '2020-01-01' } });
    expect(onChange).toHaveBeenCalledWith('2025-10-01', '2026-11-28');
  });
});

describe('search input', () => {
  it('renders a clear affordance when populated', async () => {
    const onChange = vi.fn();
    const { container } = render(<SearchInput value="checkout" onChange={onChange} placeholder="Search SKUs" />);

    expect(screen.getByPlaceholderText('Search SKUs')).toHaveValue('checkout');
    await userEvent.click(container.querySelector('button') as HTMLElement);
    expect(onChange).toHaveBeenCalledWith('');
  });
});
