import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import Input from '../components/ui/Input';
import ClassificationPage from '../pages/ClassificationPage';

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

it('preserves the input label and accessible descriptions and reveals help on hover', () => {
  render(
    <Input
      id="threshold"
      label="Threshold"
      labelHelp="An explanation"
      hint="Enter a percentage."
      error="Invalid percentage."
      aria-describedby="external-description"
    />,
  );
  const input = screen.getByRole('textbox', { name: 'Threshold' });
  const button = screen.getByRole('button', { name: 'About Threshold' });
  const tooltip = document.getElementById('threshold-help')!;
  expect(input.getAttribute('aria-describedby')).toBe(
    'external-description threshold-help threshold-hint threshold-error',
  );
  expect(button.getAttribute('aria-describedby')).toBe('threshold-help');
  expect(tooltip.hidden).toBe(true);
  fireEvent.mouseEnter(button);
  expect(screen.getByRole('tooltip').textContent).toBe('An explanation');
  // The text stays visible while moving from the trigger to the tooltip.
  fireEvent.mouseEnter(tooltip);
  expect(tooltip.hidden).toBe(false);
  fireEvent.keyDown(document, { key: 'Escape' });
  expect(tooltip.hidden).toBe(true);
  fireEvent.mouseLeave(button.parentElement!);
  fireEvent.mouseEnter(button);
  expect(tooltip.hidden).toBe(false);
  fireEvent.mouseLeave(button.parentElement!);
  expect(tooltip.hidden).toBe(true);
});

it('opens on keyboard focus, dismisses on Escape, and closes on blur', () => {
  render(<Input id="threshold" label="Threshold" labelHelp="An explanation" />);
  const button = screen.getByRole('button', { name: 'About Threshold' });
  const tooltip = document.getElementById('threshold-help')!;
  fireEvent.focus(button);
  expect(tooltip.hidden).toBe(false);
  fireEvent.keyDown(button, { key: 'Escape' });
  expect(tooltip.hidden).toBe(true);
  fireEvent.blur(button);
  fireEvent.focus(button);
  expect(tooltip.hidden).toBe(false);
  fireEvent.blur(button);
  expect(tooltip.hidden).toBe(true);
});

it('supports tap toggling and outside dismissal without submitting a form', () => {
  const submit = vi.fn();
  render(
    <form onSubmit={submit}>
      <Input id="threshold" label="Threshold" labelHelp="An explanation" />
      <button type="button">Outside</button>
    </form>,
  );
  const button = screen.getByRole('button', { name: 'About Threshold' });
  const tooltip = document.getElementById('threshold-help')!;
  fireEvent.click(button);
  expect(tooltip.hidden).toBe(false);
  fireEvent.click(button);
  expect(tooltip.hidden).toBe(true);
  fireEvent.click(button);
  expect(tooltip.hidden).toBe(false);
  fireEvent.pointerDown(screen.getByRole('button', { name: 'Outside' }));
  expect(tooltip.hidden).toBe(true);
  expect(submit).not.toHaveBeenCalled();
});

it('explains both ABC shares without modifying or submitting their values', () => {
  const fetch = vi.fn();
  vi.stubGlobal('fetch', fetch);
  const client = new QueryClient();
  render(
    <QueryClientProvider client={client}>
      <ClassificationPage />
    </QueryClientProvider>,
  );
  const a = screen.getByRole('spinbutton', { name: 'ABC share A (%)' }) as HTMLInputElement;
  const b = screen.getByRole('spinbutton', { name: 'ABC share B (%)' }) as HTMLInputElement;
  expect(a.value).toBe('80');
  expect(b.value).toBe('15');
  const helpA = screen.getByRole('button', { name: 'About ABC share A (%)' });
  const helpB = screen.getByRole('button', { name: 'About ABC share B (%)' });
  fireEvent.click(helpA);
  expect(screen.getByRole('tooltip').textContent).toContain('pick-count threshold');
  expect(screen.getByRole('tooltip').textContent).toContain('not 80% of products');
  fireEvent.pointerDown(helpB);
  fireEvent.click(helpB);
  expect(screen.getByRole('tooltip').textContent).toContain('95%');
  expect(screen.getByRole('tooltip').textContent).toContain('class C');
  expect(a.value).toBe('80');
  expect(b.value).toBe('15');
  expect(fetch).not.toHaveBeenCalled();
  client.clear();
});
