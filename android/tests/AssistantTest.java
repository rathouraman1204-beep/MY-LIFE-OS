package life.os.mobile;

import java.time.*;
import java.util.TimeZone;

public final class AssistantTest {
  private static long time(String s) {
    return LocalDateTime.parse(s).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
  }

  public static void main(String[] args) {
    AssistantRequest.submit("private",1,true);
    assert AssistantRequest.isVoice();
    assert AssistantRequest.pending(2);
    assert "private".equals(AssistantRequest.take(3));
    assert AssistantRequest.take(4)==null;
    AssistantRequest.submit("stale",0);
    assert !AssistantRequest.isVoice();
    assert AssistantRequest.take(90000L)==null;
    AssistantRequest.submit("",50);
    assert "".equals(AssistantRequest.take(51));
    TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
    long due=time("2026-12-16T23:50");
    assert ReminderClock.next(due,0,due-1000)==due;
    assert ReminderClock.next(due,0,due)==0;
    assert ReminderClock.next(due,127,due)==time("2026-12-17T23:50");
    assert ReminderClock.next(due,8,due)==time("2026-12-23T23:50");
    assert ReminderClock.next(due,36,time("2027-01-07T00:10"))==time("2027-01-08T23:50");
    TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
    due=time("2026-03-07T08:00");
    assert ReminderClock.next(due,127,due)==time("2026-03-08T08:00");
    System.out.println("One-time voice handoff, expiry and reminder clock checks passed.");
  }
}
