import { LoaderCircle } from 'lucide-react';

interface SpinnerProps {
  label?: string;
}

export default function Spinner({ label = 'Loading...' }: SpinnerProps) {
  return (
    <span className="ui-spinner" role="status">
      <LoaderCircle className="ui-spin" size={18} aria-hidden="true" />
      {label}
    </span>
  );
}
