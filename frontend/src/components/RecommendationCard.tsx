import type { Recommendation, RecommendationStrategy } from '../types/api';
import ScoreBreakdown from './ScoreBreakdown';
import './RecommendationCard.css';

type Props = {
  item: Recommendation;
  strategy: RecommendationStrategy;
  selected: boolean;
  disabled: boolean;
  onSelect: () => void;
};

export default function RecommendationCard({
  item,
  strategy,
  selected,
  disabled,
  onSelect,
}: Props) {
  const score = strategy === 'weighted_score' ? item.scoreBreakdown : null;
  const distanceLabel =
    strategy === 'nearest_feasible'
      ? 'Distance from receiving'
      : strategy === 'pick_frequency' && item.explanation.includes('distance to shipping')
        ? 'Distance to shipping'
        : strategy === 'pick_frequency' && item.explanation.includes('distance to picking')
          ? 'Distance to picking'
          : 'Distance to picking/shipping';
  const explanation =
    strategy === 'nearest_feasible'
      ? 'Suitable location ranked by shortest distance from receiving.'
      : strategy === 'pick_frequency'
        ? 'Suitable location ranked by ABC target-zone priority and outbound distance.'
        : 'Suitable location ranked by the combined distance, classification, shelf-life and volume-fit scores.';
  return (
    <div className={`recommendation-shell${selected ? ' is-selected' : ''}`}>
      <label className="recommendation">
        <input
          type="radio"
          name="location"
          checked={selected}
          disabled={disabled}
          onChange={onSelect}
        />
        <span className="recommendation-body">
          <span className="recommendation-heading">
            <strong>
              #{item.rank} · {item.locationCode}
            </strong>
            {item.rank === 1 && <span className="pill">Best match</span>}
          </span>
          <small>
            {distanceLabel}: {item.distanceMeters} m
          </small>
          {score && (
            <span className="recommendation-total">
              Weighted Score: <strong>{score.total.toFixed(3)}</strong>
            </span>
          )}
          <small>{explanation}</small>
        </span>
      </label>
      <div className="recommendation-detail">
        <section className="recommendation-capacity" aria-label="Available capacity">
          <strong>Available capacity</strong>
          {item.freeVolumeDm3 != null &&
          item.freeWeightKg != null &&
          item.remainingVolumeDm3 != null &&
          item.remainingWeightKg != null ? (
            <>
              <p>
                Free volume: {item.freeVolumeDm3} dm³ · Free weight: {item.freeWeightKg} kg
              </p>
              <p>
                After placement: {item.remainingVolumeDm3} dm³ · {item.remainingWeightKg} kg
              </p>
              <small>Capacity at recommendation time; rechecked on confirmation.</small>
            </>
          ) : (
            <p>Capacity details unavailable.</p>
          )}
        </section>
        {score && <ScoreBreakdown score={score} />}
        {strategy === 'weighted_score' && !score && (
          <p className="score-note">Score details unavailable.</p>
        )}
        <details className="score-details">
          <summary>Algorithm explanation</summary>
          <p>{item.explanation}</p>
        </details>
      </div>
    </div>
  );
}
