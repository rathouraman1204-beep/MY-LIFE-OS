import { addDaysIso, resolveBlockInterval, timeToMinutes } from '@/lib/dates';
import type { PlannerTask } from '@/types/domain';

// Compare calendar minutes in the user's timezone, including shifts begun yesterday.
export function todaySchedule(tasks: PlannerTask[], today: string, time: string) {
  const yesterday = addDaysIso(today, -1);
  const dayStart = Date.parse(today) / 60_000;
  const now = dayStart + timeToMinutes(time);
  const open = tasks.filter(task => task.status !== 'done' && (task.date === today || task.date === yesterday));
  const scheduled = open.flatMap(task => {
    const block = resolveBlockInterval(task);
    if (block) return block.end > now ? [{ task, start: block.start }] : [];
    if (task.date !== today || !task.startTime || task.startTime < time) return [];
    return [{ task, start: dayStart + timeToMinutes(task.startTime) }];
  }).sort((a, b) => a.start - b.start);

  const next = scheduled[0];
  return {
    task: next?.task ?? open.find(task => task.date === today && !task.startTime),
    inProgress: !!next && next.start <= now,
    shift: scheduled.find(item => item.task.blockType === 'work_shift')?.task,
  };
}
