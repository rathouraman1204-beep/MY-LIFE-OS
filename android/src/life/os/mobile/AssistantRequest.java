package life.os.mobile;

// Process-local, single-use handoff. No query in exported intents, storage or URLs.
final class AssistantRequest {
  private static String draft;
  private static long expires;
  private static boolean spoken;

  static synchronized void submit(String text, long now) {
    submit(text,now,false);
  }

  static synchronized void submit(String text, long now, boolean voice) {
    spoken=voice;
    draft = text;
    expires = now + 90000L;
  }

  static synchronized boolean pending(long now) {
    if (now >= expires) draft = null;
    return draft != null;
  }

  static synchronized boolean isVoice() { return spoken; }

  static synchronized String take(long now) {
    String text = draft;
    draft = null;
    return now < expires ? text : null;
  }
}
