package life.os.mobile;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import android.widget.Toast;
import java.time.LocalDate;
import org.json.JSONException;
import org.json.JSONObject;

/** Opt-in, on-device filtering. No network, screenshots, event text or saved node data. */
public final class FeedBlocker extends AccessibilityService {
  // The WebView bridge and service share the app process.
  private static boolean connected;
  private final Handler main = new Handler(Looper.getMainLooper());
  private String pendingPackage;
  private int pendingWindow;
  private long nextScan;
  private boolean queued;
  private TextView banner;
  private final Runnable inspect = this::checkViewer;
  private final Runnable clearBanner = this::hideBanner;

  static SharedPreferences prefs(Context context) {
    return context.getSharedPreferences("feed_blocker", MODE_PRIVATE);
  }

  static String status(Context context) throws JSONException {
    SharedPreferences p = prefs(context);
    boolean today = LocalDate.now().toString().equals(p.getString("day", ""));
    JSONObject result = new JSONObject().put("connected", connected).put("banner", p.getBoolean("banner", true));
    for (String key : new String[]{"reels", "shorts"}) {
      result.put(key, p.getBoolean(key, false));
      result.put(key + "Count", today ? p.getInt(key + "Count", 0) : 0);
    }
    return result.toString();
  }

  static String configure(Context context, JSONObject value) throws JSONException {
    prefs(context).edit()
        .putBoolean("reels", value.getBoolean("reels"))
        .putBoolean("shorts", value.getBoolean("shorts"))
        .putBoolean("banner", value.getBoolean("banner")).apply();
    return status(context);
  }

  static void count(Context context, String key) {
    SharedPreferences p = prefs(context);
    String day = LocalDate.now().toString();
    boolean reset = !day.equals(p.getString("day", ""));
    SharedPreferences.Editor edit = p.edit();
    if (reset) edit.putString("day", day).putInt("reelsCount", 0).putInt("shortsCount", 0);
    edit.putInt(key + "Count", reset ? 1 : p.getInt(key + "Count", 0) + 1).apply();
  }

  @Override protected void onServiceConnected() {
    super.onServiceConnected();
    connected = true;
  }

  @Override public void onAccessibilityEvent(AccessibilityEvent event) {
    String key = FeedRules.key(event.getPackageName());
    if (key == null || !prefs(this).getBoolean(key, false)) return;
    pendingPackage = event.getPackageName().toString();
    pendingWindow = event.getWindowId();
    // Coalesce video progress and list redraws without indefinitely postponing inspection.
    if (!queued) {
      queued = true;
      main.postDelayed(inspect, Math.max(60, nextScan - SystemClock.uptimeMillis()));
    }
  }

  private void checkViewer() {
    queued = false;
    nextScan = SystemClock.uptimeMillis() + 300;
    String pkg = pendingPackage;
    String key = FeedRules.key(pkg);
    if (key == null || !prefs(this).getBoolean(key, false)
        || !getSystemService(PowerManager.class).isInteractive()
        || getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
    AccessibilityNodeInfo root = getRootInActiveWindow();
    if (root == null) return;
    try {
      if (!sameWindow(root, pkg) || !isViewer(root, pkg)) return;
    } finally {
      root.recycle();
    }
    // Back is global. Check the foreground package and window again after traversal.
    AccessibilityNodeInfo current = getRootInActiveWindow();
    if (current == null) return;
    try {
      if (!sameWindow(current, pkg)) return;
    } finally {
      current.recycle();
    }
    nextScan = SystemClock.uptimeMillis() + 1500;
    if (!performGlobalAction(GLOBAL_ACTION_BACK)) return;
    count(this, key);
    if (prefs(this).getBoolean("banner", true)) showBanner("reels".equals(key) ? "Reels" : "Shorts");
  }

  private boolean sameWindow(AccessibilityNodeInfo node, String pkg) {
    return node.getWindowId() == pendingWindow && pkg.equals(String.valueOf(node.getPackageName()));
  }

  static boolean isViewer(AccessibilityNodeInfo root, String pkg) {
    Rect frame = new Rect();
    root.getBoundsInScreen(frame);
    if (frame.isEmpty()) return false;
    return FeedRules.matches(new Scan().visit(root, pkg, frame, 0));
  }

  // Bound work even on very large, partially loaded feeds.
  private static final class Scan {
    private int remaining = 160;
    private final Rect bounds = new Rect();

    int visit(AccessibilityNodeInfo node, String pkg, Rect frame, int depth) {
      remaining--;
      if (depth > 24 || !pkg.equals(String.valueOf(node.getPackageName()))) return 0;
      int signals = 0;
      String id = node.getViewIdResourceName();
      if (id != null && node.isVisibleToUser()) {
        node.getBoundsInScreen(bounds);
        if (bounds.intersect(frame)) {
          boolean large = bounds.height() >= frame.height() * 0.55 && bounds.width() >= frame.width() * 0.55;
          signals = FeedRules.signal(pkg, id, node.isSelected(), large);
        }
      }
      int children = node.getChildCount();
      for (int i = 0; i < children && remaining > 0 && !FeedRules.matches(signals); i++) {
        AccessibilityNodeInfo child = node.getChild(i);
        if (child == null) { remaining--; continue; }
        try {
          signals |= visit(child, pkg, frame, depth + 1);
        } finally {
          child.recycle();
        }
      }
      return signals;
    }
  }

  private void showBanner(String label) {
    hideBanner();
    float dp = getResources().getDisplayMetrics().density;
    TextView view = new TextView(this);
    view.setText(label + " blocked  ·  Life OS");
    view.setTextSize(14);
    view.setTextColor(0xfff5f3ff);
    int inset = Math.round(dp * 12);
    view.setPadding(inset * 2, inset, inset * 2, inset);
    GradientDrawable pill = new GradientDrawable();
    pill.setCornerRadius(dp * 40);
    pill.setColor(0xf0222035);
    pill.setStroke(Math.max(1, Math.round(dp)), 0x557f7dec);
    view.setBackground(pill);
    WindowManager.LayoutParams params = new WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT);
    params.gravity = Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
    params.y = Math.round(dp * 92);
    try {
      getSystemService(WindowManager.class).addView(view, params);
      banner = view;
      main.postDelayed(clearBanner, 1600);
    } catch (WindowManager.BadTokenException | SecurityException unavailable) {
      Toast.makeText(this, view.getText(), Toast.LENGTH_SHORT).show();
    }
  }

  private void hideBanner() {
    main.removeCallbacks(clearBanner);
    if (banner == null) return;
    if (banner.isAttachedToWindow()) getSystemService(WindowManager.class).removeView(banner);
    banner = null;
  }

  @Override public void onInterrupt() {
    main.removeCallbacks(inspect);
    queued = false;
    hideBanner();
  }

  @Override public void onDestroy() {
    connected = false;
    onInterrupt();
    super.onDestroy();
  }
}
