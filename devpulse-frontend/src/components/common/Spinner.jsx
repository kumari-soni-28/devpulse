import { Loader2 } from 'lucide-react';

export function Spinner({ size = 'md', className = '' }) {
  const sizes = {
    sm: 'h-4 w-4',
    md: 'h-5 w-5',
    lg: 'h-8 w-8',
  };
  return <Loader2 className={`animate-spin text-indigo-600 ${sizes[size]} ${className}`} />;
}

export function FullPageLoader({ label = 'Loading...' }) {
  return (
    <div className="min-h-screen flex flex-col items-center justify-center bg-slate-50 gap-3">
      <Spinner size="lg" />
      <p className="text-sm font-medium text-slate-600">{label}</p>
    </div>
  );
}

export function SectionLoader({ label = 'Loading data...' }) {
  return (
    <div className="flex items-center justify-center py-14 gap-2.5 text-slate-500">
      <Spinner size="md" />
      <span className="text-sm font-medium">{label}</span>
    </div>
  );
}
