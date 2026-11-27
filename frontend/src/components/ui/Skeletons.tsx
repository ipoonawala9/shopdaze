export function GridSkeleton({ count = 6 }: { count?: number }) {
  return (
    <ul className="grid grid-cols-2 gap-x-3 gap-y-8 sm:gap-x-5 lg:grid-cols-3" aria-hidden="true">
      {Array.from({ length: count }, (_, i) => (
        <li key={i}>
          <div className="aspect-[3/4] animate-pulse rounded-2xl bg-blush" />
          <div className="mt-3 h-3 w-2/3 animate-pulse rounded bg-blush" />
          <div className="mt-2 h-3 w-1/3 animate-pulse rounded bg-blush" />
        </li>
      ))}
    </ul>
  );
}

export function BlockSkeleton({ className = "h-64" }: { className?: string }) {
  return <div aria-hidden="true" className={`animate-pulse rounded-3xl bg-blush ${className}`} />;
}
