package life.os.mobile;

/** Guard the passive fallback against stale fixes, drift and repeated notifications. */
final class PlaceReading {
  static Boolean classify(float distance, float accuracy, long ageMs) {
    if (!Float.isFinite(distance) || !Float.isFinite(accuracy) || accuracy <= 0 || accuracy > 100
        || ageMs < 0 || ageMs > 120000 || Math.abs(distance - 150f) <= accuracy) return null;
    return distance < 150f;
  }

  static boolean remind(long detected,long now,boolean inside,boolean checkedIn) {
    return inside!=checkedIn && detected>0 && now-detected>=300000L && now-detected<900000L;
  }

  static boolean repeat(boolean inside, boolean lastInside, long lastAt, long now) {
    return inside == lastInside && lastAt > 0 && now >= lastAt && now - lastAt < 900000L;
  }
}
