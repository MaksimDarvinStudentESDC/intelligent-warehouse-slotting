import type { Recommendation, RecommendationStrategy } from '../types/api';

const factors = [
  ['distanceContribution', 'distance'],
  ['classificationContribution', 'demand classification'],
  ['expiryContribution', 'shelf-life accessibility'],
  ['utilizationContribution', 'volume fit'],
] as const;

function expiryText(expiry: string | null, today: string) {
  if (!expiry) return 'No expiry date recorded.';
  // Compare calendar dates without shifting either date across a DST boundary.
  const days = (Date.parse(expiry) - Date.parse(today)) / 86400000;
  if (!Number.isInteger(days)) return 'Expiry date unavailable.';
  if (days < 0) return 'Expiry date has passed. Refresh recommendations.';
  if (!days) return 'Expires today.';
  return `Expires in ${days} ${days === 1 ? 'day' : 'days'}.`;
}

function advantage(item: Recommendation, other: Recommendation) {
  const best = item.rank === 1 ? item : other;
  const alternative = item.rank === 1 ? other : item;
  const a = best.scoreBreakdown;
  const b = alternative.scoreBreakdown;
  if (!a || !b) return '';
  if (a.total === b.total) return 'Both locations have the same weighted score.';
  if (!(a.total > b.total)) return '';
  const gains = factors.map(([key, label]) => ({ label, gain: a[key] - b[key] }));
  const largest = Math.max(...gains.map((factor) => factor.gain));
  const leaders = gains.filter(({ gain }) => Math.abs(gain - largest) < 1e-9);
  if (largest < 0.0005 || leaders.length !== 1) return '';
  const subject = item.rank === 1 ? 'The' : 'The leader’s';
  return `${subject} largest scoring advantage comes from ${leaders[0].label} (+${largest.toFixed(3)}).`;
}

export function locationExplanation(
  item: Recommendation,
  strategy: RecommendationStrategy,
  other?: Recommendation,
  expiry?: string | null,
  today?: string,
) {
  const parts: string[] = [];
  if (other) {
    const delta = Number((item.distanceMeters - other.distanceMeters).toFixed(3));
    parts.push(
      delta === 0
        ? `Same distance as #${other.rank}.`
        : `${Math.abs(delta)} m ${delta < 0 ? 'closer' : 'farther'} than #${other.rank}.`,
    );
    if (strategy === 'weighted_score') parts.push(advantage(item, other));
  } else {
    parts.push('No other location shown for comparison.');
  }
  if (strategy === 'pick_frequency') {
    if (item.explanation.includes('target zone match')) parts.push('Matches the ABC target zone.');
    else if (item.explanation.includes('outside target zone'))
      parts.push('Outside the ABC target zone.');
    else if (item.explanation.includes('ABC classification missing'))
      parts.push('No ABC class. Ranked by distance.');
  }
  if (expiry !== undefined && today) parts.push(expiryText(expiry, today));
  if (item.remainingVolumeDm3 != null)
    parts.push(
      item.remainingVolumeDm3 === 0
        ? 'Placement uses all remaining volume.'
        : `${item.remainingVolumeDm3} dm³ free after placement.`,
    );
  return parts.filter(Boolean).join(' ');
}
