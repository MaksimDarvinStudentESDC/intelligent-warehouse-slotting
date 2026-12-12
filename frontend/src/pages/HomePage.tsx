import { Link } from 'react-router-dom';
import { PackagePlus, MapPinned, ChartNoAxesCombined, History } from 'lucide-react';

import LatestExperimentSummary from '../components/LatestExperimentSummary';
import { useAuth } from '../context/AuthContext';
import { canAccess } from '../context/permissions';
export default function HomePage() {
  const { user } = useAuth();
  if (!user) return null;
  return (
    <>
      <div className="eyebrow">OPERATIONS OVERVIEW</div>
      <h1>Warehouse workspace</h1>
      <p className="lead">
        Manage incoming batches, review suitable storage locations and compare placement strategies.
      </p>
      <div className="tiles">
        {canAccess(user.role, '/receive') && (
          <Link className="tile" to="/receive">
            <PackagePlus />
            <h2>Receive a batch</h2>
            <p>Register incoming goods and request ranked locations.</p>
            <strong>Start receiving →</strong>
          </Link>
        )}
        {canAccess(user.role, '/locations') && (
          <Link className="tile" to="/locations">
            <MapPinned />
            <h2>Storage locations</h2>
            <p>Inspect location capacities and occupancy.</p>
            <strong>View locations →</strong>
          </Link>
        )}
        {canAccess(user.role, '/movements') && (
          <Link className="tile" to="/movements">
            <History />
            <h2>Movement history</h2>
            <p>Review stock movements and batch placements.</p>
            <strong>View movements →</strong>
          </Link>
        )}
        {canAccess(user.role, '/compare') && (
          <Link className="tile" to="/compare">
            <ChartNoAxesCombined />
            <h2>Strategy comparison</h2>
            <p>Evaluate the optimized strategy against two baselines.</p>
            <strong>View experiments →</strong>
          </Link>
        )}
      </div>
      {canAccess(user.role, '/compare') && (
        <div className="section-spacing">
          <LatestExperimentSummary />
        </div>
      )}
    </>
  );
}
