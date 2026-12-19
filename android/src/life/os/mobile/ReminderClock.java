package life.os.mobile;

import java.util.Calendar;

/** Advance on the local calendar, preserving the time of day across clock changes. */
final class ReminderClock {
  static long next(long due, int weekdays, long now) {
    if (due > now) return due;
    if ((weekdays & 127) == 0 || due <= 0) return 0;
    Calendar candidate = Calendar.getInstance();
    candidate.setTimeInMillis(due);
    int hour = candidate.get(Calendar.HOUR_OF_DAY), minute = candidate.get(Calendar.MINUTE);
    candidate.setTimeInMillis(now);
    candidate.set(Calendar.HOUR_OF_DAY,hour);
    candidate.set(Calendar.MINUTE,minute);
    candidate.set(Calendar.SECOND,0);
    candidate.set(Calendar.MILLISECOND,0);
    for (int i=0; i<=7; i++) {
      int day = candidate.get(Calendar.DAY_OF_WEEK)-1;
      if (candidate.getTimeInMillis()>now && (weekdays & (1 << day))!=0)
        return candidate.getTimeInMillis();
      candidate.add(Calendar.DATE,1);
    }
    return 0;
  }
}
