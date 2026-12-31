import { ChevronLeft, ChevronRight } from 'lucide-react';
import { Button } from './button';

/** "‹ December 2026 ›": the page heading for a month, with its previous and next buttons. */
export function MonthNav({
  label,
  onPrevious,
  onNext,
  nextDisabled,
}: {
  label: string;
  onPrevious: () => void;
  onNext: () => void;
  nextDisabled?: boolean;
}) {
  return (
    <div className="flex items-center gap-1">
      <h2 className="mr-1 min-w-36 text-base font-semibold" aria-live="polite">
        {label}
      </h2>
      <Button variant="ghost" size="icon" aria-label="Previous month" onClick={onPrevious}>
        <ChevronLeft className="h-4 w-4" aria-hidden />
      </Button>
      <Button
        variant="ghost"
        size="icon"
        aria-label="Next month"
        disabled={nextDisabled}
        onClick={onNext}
      >
        <ChevronRight className="h-4 w-4" aria-hidden />
      </Button>
    </div>
  );
}
