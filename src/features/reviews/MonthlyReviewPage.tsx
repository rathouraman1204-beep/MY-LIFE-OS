import { useState } from 'react';
import { Input } from '@/components/ui';
import { usePreferences } from '@/db/hooks';
import { addMonthsIso, currentMonthIso, formatMonthLabel, getDaysInMonth } from '@/lib/dates';
import { ReviewReportView } from './ReviewReportView';

export default function MonthlyReviewPage() {
  const prefs = usePreferences();
  const [month, setMonth] = useState(currentMonthIso(prefs.timezone));

  const startIso = `${month}-01`;
  const endIso = `${month}-${String(getDaysInMonth(month)).padStart(2, '0')}`;
  const prevMonth = addMonthsIso(month, -1);
  const prevStartIso = `${prevMonth}-01`;
  const prevEndIso = `${prevMonth}-${String(getDaysInMonth(prevMonth)).padStart(2, '0')}`;

  return (
    <ReviewReportView
      periodLabel={`Monthly Review — ${formatMonthLabel(month)}`}
      startIso={startIso}
      endIso={endIso}
      prevStartIso={prevStartIso}
      prevEndIso={prevEndIso}
      controls={
        <Input
          type="month"
          value={month}
          onChange={(e) => setMonth(e.target.value)}
          className="w-40"
        />
      }
    />
  );
}
