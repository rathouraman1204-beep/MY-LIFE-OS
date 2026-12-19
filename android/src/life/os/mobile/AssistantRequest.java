package life.os.mobile;

// Process-local, single-use handoff. No query in exported intents, storage or URLs.
final class AssistantRequest {
  private static String draft;
  private static long expires;

  static synchronized void submit(String text, long now) {
    draft = text;
    expires = now + 90000L;
  }

  static synchronized boolean pending(long now) {
    if (now >= expires) draft = null;
    return draft != null;
  }

  static synchronized String take(long now) {
    String text = draft;
    draft = null;
    return now < expires ? text : null;
  }
}
