import { panelCard } from '../styles/ui';
import { SkeletonBar } from './common/Skeleton';


const CardSkeleton = ({ lines }: { lines: string[] }) => (
  <div className={`${panelCard} p-5 sm:p-6`}>
    <SkeletonBar className="h-5 w-40" />
    <div className="mt-4 space-y-2.5">
      {lines.map((width, index) => (
        <SkeletonBar key={index} className={`h-3.5 ${width}`} />
      ))}
    </div>
  </div>
);

export const UserDashboardSkeleton = () => (
  <div role="status" aria-live="polite" className="space-y-5 sm:space-y-6">
    <span className="sr-only">Chargement de ton tableau de bord…</span>
    <div aria-hidden="true" className={`${panelCard} p-5 sm:p-6`}>
      <div className="flex items-center justify-between gap-3">
        <SkeletonBar className="h-5 w-36" />
        <SkeletonBar className="h-5 w-28 rounded-full" />
      </div>
      <SkeletonBar className="mt-5 h-10 w-24" />
      <SkeletonBar className="mt-4 h-1.5 w-full rounded-full" />
      <div className="mt-4 grid grid-cols-3 gap-3">
        <SkeletonBar className="h-12" />
        <SkeletonBar className="h-12" />
        <SkeletonBar className="h-12" />
      </div>
    </div>
    <div aria-hidden="true" className="grid gap-5 md:grid-cols-2 md:gap-6">
      <CardSkeleton lines={['w-full', 'w-5/6', 'w-2/3']} />
      <CardSkeleton lines={['w-full', 'w-3/4', 'w-1/2']} />
    </div>
    <div aria-hidden="true">
      <CardSkeleton lines={['w-full', 'w-full', 'w-4/5']} />
    </div>
  </div>
);
