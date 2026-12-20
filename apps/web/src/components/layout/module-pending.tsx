import { Badge } from '@/components/ui/badge';
import { EmptyState } from '@/components/ui/empty-state';
import { PageHeader } from '@/components/ui/page-header';
import { navItem } from '@/lib/nav';

/** Honest placeholder for modules that are on the roadmap but not built yet. */
export function ModulePending({ href }: { href: string }) {
  const item = navItem(href);
  return (
    <>
      <PageHeader title={item.label} />
      <EmptyState
        icon={item.icon}
        title={`${item.label} isn't available yet`}
        description={
          <>
            <p>{item.summary}</p>
            <p className="mt-3"><Badge>Planned for roadmap phase {item.phase}</Badge></p>
          </>
        }
      />
    </>
  );
}
