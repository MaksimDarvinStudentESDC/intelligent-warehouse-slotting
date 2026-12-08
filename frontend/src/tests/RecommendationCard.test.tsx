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
