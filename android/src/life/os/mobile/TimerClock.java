package life.os.mobile;

import java.util.Locale;

/** One wall-clock snapshot for the notification and widget. No per-second polling. */
final class TimerClock {
  final boolean timed, running, idle, finished, canExtend;
  final long target, elapsed, shown, due, origin;
  final String label;

  TimerClock(String mode, String phase, String status, long started, long previous, long target, long now) {
    timed = !"stopwatch".equals(mode);
    running = "running".equals(status);
    idle = !"paused".equals(status) && !running;
    label = !timed ? "Stopwatch" : "break".equals(phase) ? "Break" : "Focus";
    this.target = timed ? target : 0;
    elapsed = idle ? 0 : previous + (running ? Math.max(0, now - started) : 0);
    shown = timed ? Math.max(0, target - elapsed) : elapsed;
    finished = timed && running && shown == 0;
    canExtend = timed && !idle && !finished && target <= 175 * 60000L;
    origin = now - elapsed;
    due = origin + this.target;
  }

  String formatted() {
    long seconds = (shown + (timed ? 999 : 0)) / 1000;
    long minutes = seconds / 60;
    return minutes < 60
        ? String.format(Locale.ROOT, "%02d:%02d", minutes, seconds % 60)
        : String.format(Locale.ROOT, "%d:%02d:%02d", minutes / 60, minutes % 60, seconds % 60);
  }
}
