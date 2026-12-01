import type { ScoreBreakdown as Score } from '../types/api';

export default function ScoreBreakdown({ score }: { score: Score }) {
  const factors = [
    ['Distance', score.distance, score.distanceContribution],
    ['ABC/XYZ classification', score.classification, score.classificationContribution],
    ['Shelf-life accessibility', score.expiry, score.expiryContribution],
    ['Volume fit', score.utilization, score.utilizationContribution],
  ] as const;
  return (
    <details className="score-details">
      <summary>Score breakdown</summary>
      <p className="score-note">
        Factor scores are normalized to 0–1. Contributions include the configured weights.
      </p>
      {factors.map(([name, value, contribution]) => (
        <div className="score-factor" key={name}>
          <div className="score-line">
            <span>{name}</span>
            <strong>{value.toFixed(3)}</strong>
          </div>
          <meter min={0} max={1} value={value} aria-label={`${name} score`} />
          <small>Contribution: +{contribution.toFixed(3)}</small>
        </div>
      ))}
      <p className="score-note">Total: {score.total.toFixed(3)} (rounded for display)</p>
      {score.classificationMissing && (
        <p className="score-warning">
          Classification unavailable; neutral classification score used.
        </p>
      )}
      {score.expiryUnknown && (
        <p className="score-warning">Expiry date unavailable; neutral shelf-life score used.</p>
      )}
    </details>
  );
}
