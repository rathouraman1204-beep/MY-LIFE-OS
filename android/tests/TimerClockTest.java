package life.os.mobile;

public final class TimerClockTest {
  public static void main(String[] args) {
    long minute = 60_000, start = 1_700_000_000_000L;
    TimerClock idle = new TimerClock("pomodoro", "focus", "idle", 0, 0, 25*minute, start);
    assert idle.idle && !idle.canExtend && idle.formatted().equals("25:00");
    TimerClock focus = new TimerClock("pomodoro", "focus", "running", start, 0, 25*minute, start+minute+200);
    assert focus.running && focus.canExtend && focus.due == start+25*minute;
    assert focus.formatted().equals("24:00");
    TimerClock paused = new TimerClock("pomodoro", "focus", "paused", 0, focus.elapsed, 25*minute, start+5*minute);
    assert !paused.running && !paused.idle && paused.shown == focus.shown;
    TimerClock extended = new TimerClock("pomodoro", "focus", "running", start+6*minute,
        paused.elapsed, 30*minute, start+7*minute);
    assert extended.shown == paused.shown+4*minute && extended.due == start+35*minute-200;
    TimerClock done = new TimerClock("pomodoro", "break", "running", start, 0, 5*minute, start+5*minute);
    assert done.finished && !done.canExtend && done.formatted().equals("00:00") && done.label.equals("Break");
    TimerClock max = new TimerClock("pomodoro", "focus", "running", start, 0, 180*minute, start);
    assert !max.canExtend && max.formatted().equals("3:00:00");
    TimerClock watch = new TimerClock("stopwatch", "focus", "running", start, 1100, 0, start+61*minute);
    assert !watch.timed && !watch.canExtend && !watch.finished && watch.origin == start-1100;
    assert watch.formatted().equals("1:01:01");
    System.out.println("Timer clock checks passed");
  }
}
