import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import RecommendationCard from '../components/RecommendationCard';

afterEach(cleanup);

it('renders markup in a recommendation location code as literal text', () => {
  const locationCode = '<b data-test-marker>Storage A</b>';
  const { container } = render(
    <RecommendationCard
      item={{
        rank: 1,
        locationId: 2,
        locationCode,
        distanceMeters: 7,
        explanation: 'Passes hard constraints',
        scoreBreakdown: null,
        locationVersion: 0,
      }}
      strategy="nearest_feasible"
      selected={false}
      disabled={false}
      onSelect={vi.fn()}
    />,
  );
  expect(screen.getByText(locationCode, { exact: false })).toBeTruthy();
  expect(container.querySelector('[data-test-marker]')).toBeNull();
});
