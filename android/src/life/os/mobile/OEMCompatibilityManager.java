package life.os.mobile;

import android.os.Build;
import java.util.Locale;

/** Guidance only. Vendor-specific activities frequently change or require privileged access. */
final class OEMCompatibilityManager {
  static String family() { return family(Build.MANUFACTURER,Build.BRAND); }
  static String family(String manufacturer,String brand) {
    String device=(manufacturer+" "+brand).toLowerCase(Locale.ROOT);
    if (device.contains("vivo") || device.contains("iqoo")) return "vivo";
    if (device.contains("oneplus")) return "oneplus";
    if (device.contains("oppo") || device.contains("realme")) return "oppo";
    if (device.contains("xiaomi") || device.contains("redmi") || device.contains("poco")) return "xiaomi";
    if (device.contains("samsung")) return "samsung";
    return "android";
  }
}
