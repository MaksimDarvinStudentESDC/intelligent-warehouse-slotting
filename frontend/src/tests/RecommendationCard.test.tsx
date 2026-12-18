import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import RecommendationCard from '../components/RecommendationCard';
import type { Recommendation } from '../types/api';

const item: Recommendation = {
  rank: 1,
  locationId: 2,
  locationCode: 'ST-02',
  distanceMeters: 7,
  explanation: 'Passes hard constraints',
  locationVersion: 0,
  scoreBreakdown: {
    distance: 1,
    classification: 1,
    expiry: 0.5,
    utilization: 0.5,
    distanceContribution: 0.35,
    classificationContribution: 0.25,
    expiryContribution: 0.125,
    utilizationContribution: 0.075,
    total: 0.7999999999999999,
    classificationMissing: false,
    expiryUnknown: false,
  },
};
afterEach(cleanup);
describe('RecommendationCard', () => {
  it('displays the backend total and contributions', () => {
    render(
      <RecommendationCard
        item={item}
        strategy="weighted_score"
        selected
        disabled={false}
        onSelect={vi.fn()}
      />,
    );
    expect(screen.getByText('0.800')).toBeTruthy();
    fireEvent.click(screen.getByText('Score breakdown'));
    expect(screen.getByText('Contribution: +0.350')).toBeTruthy();
    expect(screen.getByText('Contribution: +0.075')).toBeTruthy();
  });
  it('explains a difference between the rounded contributions and displayed total', () => {
    const score = {
      ...item.scoreBreakdown!,
      distanceContribution: 0.1114,
      classificationContribution: 0.1114,
      expiryContribution: 0.1114,
      utilizationContribution: 0.1114,
      total: 0.4456,
    };
    render(
      <RecommendationCard
        item={{ ...item, scoreBreakdown: score }}
        strategy="weighted_score"
        selected
        disabled={false}
        onSelect={vi.fn()}
      />,
    );
    fireEvent.click(screen.getByText('Score breakdown'));
    expect(screen.getAllByText('Contribution: +0.111')).toHaveLength(4);
    expect(screen.getByText('Display rounding: +0.002')).toBeTruthy();
    expect(screen.getByText('Total: 0.446 (rounded for display)')).toBeTruthy();
  });
  it.each(['nearest_feasible', 'pick_frequency'] as const)(
    'does not display scores for %s',
    (strategy) => {
      render(
        <RecommendationCard
          item={{ ...item, scoreBreakdown: null }}
          strategy={strategy}
          selected={false}
          disabled={false}
          onSelect={vi.fn()}
        />,
      );
      expect(screen.queryByText('Score breakdown')).toBeNull();
      expect(screen.queryByText('Weighted Score:')).toBeNull();
    },
  );
  it('shows missing-data warnings', () => {
    render(
      <RecommendationCard
        item={{
          ...item,
          scoreBreakdown: {
            ...item.scoreBreakdown!,
            classificationMissing: true,
            expiryUnknown: true,
          },
        }}
        strategy="weighted_score"
        selected
        disabled={false}
        onSelect={vi.fn()}
      />,
    );
    fireEvent.click(screen.getByText('Score breakdown'));
    expect(screen.getByText(/Classification unavailable/)).toBeTruthy();
    expect(screen.getByText(/Expiry date unavailable/)).toBeTruthy();
  });
  it.each(['nearest_feasible', 'pick_frequency', 'weighted_score'] as const)(
    'shows capacity for %s',
    (strategy) => {
      render(
        <RecommendationCard
          item={{
            ...item,
            freeVolumeDm3: 120,
            freeWeightKg: 80,
            remainingVolumeDm3: 60,
            remainingWeightKg: 50,
          }}
          strategy={strategy}
          selected
          disabled={false}
          onSelect={vi.fn()}
        />,
      );
      expect(screen.getByText('Free volume: 120 dm³ · Free weight: 80 kg')).toBeTruthy();
      expect(screen.getByText('After placement: 60 dm³ · 50 kg')).toBeTruthy();
    },
  );
  it('keeps selection separate from score details', () => {
    const onSelect = vi.fn();
    render(
      <RecommendationCard
        item={item}
        strategy="weighted_score"
        selected={false}
        disabled={false}
        onSelect={onSelect}
      />,
    );
    fireEvent.click(screen.getByText('Score breakdown'));
    expect(onSelect).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('radio', { name: /ST-02/ }));
    expect(onSelect).toHaveBeenCalledTimes(1);
  });
});

describe('Location-specific explanations', () => {
  const best = { ...item, distanceMeters: 19, remainingVolumeDm3: 240 };
  const next = {
    ...item,
    rank: 2,
    locationId: 3,
    locationCode: 'ST-03',
    remainingVolumeDm3: 0,
    scoreBreakdown: {
      ...item.scoreBreakdown!,
      distanceContribution: 0.4,
      utilizationContribution: 0,
      total: 0.775,
    },
  };
  function show(
    current: Recommendation,
    other?: Recommendation,
    expiry: string | null = '2026-03-31',
    strategy: 'weighted_score' | 'nearest_feasible' | 'pick_frequency' = 'weighted_score',
  ) {
    const { container } = render(
      <RecommendationCard
        item={current}
        comparison={other}
        strategy={strategy}
        today="2026-03-22"
        expiryDate={expiry}
        selected={false}
        disabled={false}
        onSelect={vi.fn()}
      />,
    );
    return container.querySelector('.location-explanation')!.textContent!;
  }
  it('explains why a farther winner leads using contribution differences', () => {
    const text = show(best, next);
    expect(text).toContain('12 m farther than #2.');
    expect(text).toContain('volume fit (+0.075)');
    expect(text).toContain('Expires in 9 days.');
    expect(text).toContain('240 dm³ free after placement.');
    expect(screen.getByText('Score breakdown')).toBeTruthy();
  });
  it('compares an alternative with the leader and handles a full location', () => {
    const text = show(next, best, null);
    expect(text).toContain('12 m closer than #1.');
    expect(text).toContain('No expiry date recorded.');
    expect(text).toContain('uses all remaining volume');
  });
  it('does not invent a comparison or capacity when only one result is shown', () => {
    const text = show(item, undefined, '2026-03-22');
    expect(text).toContain('Expires today.');
    expect(text).not.toMatch(/than #|dm³|advantage/);
  });
  it('reports ties without claiming a score advantage', () => {
    const text = show(item, { ...next, scoreBreakdown: item.scoreBreakdown }, '2026-03-23');
    expect(text).toContain('Same distance as #2.');
    expect(text).toContain('same weighted score');
    expect(text).toContain('Expires in 1 day.');
  });
  it.each(['nearest_feasible', 'pick_frequency'] as const)(
    'does not assign weighted reasons to %s',
    (strategy) => {
      const text = show(
        { ...best, explanation: 'target zone match', distanceMeters: 6.8 },
        next,
        null,
        strategy,
      );
      expect(text).toContain('0.2 m closer than #2.');
      expect(text).not.toContain('scoring advantage');
      expect(text.includes('ABC target zone')).toBe(strategy === 'pick_frequency');
    },
  );
});
