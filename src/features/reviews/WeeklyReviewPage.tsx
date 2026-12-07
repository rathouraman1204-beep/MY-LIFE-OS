import { useState } from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { Button } from '@/components/ui';
import { usePreferences } from '@/db/hooks';
import { addDaysIso, getWeekBounds, todayIso } from '@/lib/dates';
import { ReviewReportView } from './ReviewReportView';

export default function WeeklyReviewPage() {
  const prefs = usePreferences();
  const [anchorDate, setAnchorDate] = useState(todayIso(prefs.timezone));

  const { start, end } = getWeekBounds(anchorDate);
  const prevStart = addDaysIso(start, -7);
  const prevEnd = addDaysIso(end, -7);

  return (
    <ReviewReportView
      periodLabel="Weekly Review"
      startIso={start}
      endIso={end}
      prevStartIso={prevStart}
      prevEndIso={prevEnd}
      controls={
        <div className="flex items-center gap-1.5">
          <Button
            size="sm"
            variant="secondary"
            onClick={() => setAnchorDate((d) => addDaysIso(d, -7))}
          >
            <ChevronLeft className="h-4 w-4" /> Prev Week
          </Button>
          <Button
            size="sm"
            variant="secondary"
            onClick={() => setAnchorDate((d) => addDaysIso(d, 7))}
          >
            Next Week <ChevronRight className="h-4 w-4" />
          </Button>
        </div>
      }
    />
  );
}
