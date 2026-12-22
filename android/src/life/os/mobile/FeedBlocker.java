package life.os.mobile;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.Toast;
import java.util.*;
import org.json.*;

/** Opt-in device rules only. Never send event text, address bars or nodes to the bridge. */
public final class FeedBlocker extends AccessibilityService {
  private static FeedBlocker live;
  private final Handler main = new Handler(Looper.getMainLooper());
  private String pendingPackage="", snapResult="unchecked", issue="";
  private int pendingWindow;
  private long nextScan, probeUntil;
  private boolean queued, barSeen;
  private ProtectionPanel panel;
  private final Runnable inspect = this::checkViewer;
  private final Runnable clearPanel = this::hidePanel;
  private final Runnable timeout = ()->{ if(panel!=null) panel.dismiss(); };
  private final Runnable boundary = ()->{ schedule(); recheck(); };
  private final Runnable endProbe = this::subscribe;

  static SharedPreferences prefs(Context c) { return Protection.prefs(c); }
  static void count(Context c,String key) { Protection.count(c,key); }

  static String status(Context c) throws JSONException {
    FeedBlocker service=live;
    return Protection.status(c).put("connected",connected() && PermissionManager.access(c))
        .put("health",ServiceHealthManager.status(c))
        .put("probe",service!=null && service.probing())
        .put("snapResult",service!=null?service.snapResult:"unchecked")
        .put("barSeen",service!=null && service.barSeen)
        .put("issue",service!=null?service.issue:"").toString();
  }
  static String configure(Context c,JSONObject value) throws JSONException {
    try { Protection.save(c,value); }
    catch (IllegalArgumentException invalid) {
      return new JSONObject().put("error",invalid.getMessage()).toString();
    }
    if (live!=null) {
      live.issue="";
      live.hidePanel();
      restore();
      recheck();
    }
    ServiceHealthManager.rulesChanged(c);
    return status(c);
  }
  static String probe(Context c) throws JSONException {
    if (live!=null) {
      live.snapResult="waiting";
      live.probeUntil=SystemClock.elapsedRealtime()+60000;
      live.main.removeCallbacks(live.endProbe);
      live.main.postDelayed(live.endProbe,60000);
      live.subscribe();
    }
    return status(c);
  }
  private boolean probing() { return SystemClock.elapsedRealtime()<probeUntil; }
  private void subscribe() {
    AccessibilityServiceInfo info=getServiceInfo();
    if (info==null) return;
    List<String> packages=new ArrayList<>();
    if (Protection.enabled(this,"reels")) packages.add(FeedRules.INSTAGRAM);
    if (Protection.enabled(this,"shorts")) packages.add(FeedRules.YOUTUBE);
    if (ScreenDetector.snapchat(this) || probing()) packages.add(Protection.SNAP);
    if (Protection.enabled(this,"web")) packages.addAll(ScreenDetector.BROWSERS.keySet());
    // An empty Android package filter would subscribe to every package.
    if(packages.isEmpty()) packages.add(getPackageName());
    info.packageNames=packages.toArray(new String[0]);
    setServiceInfo(info);
  }
  private void schedule() {
    main.removeCallbacks(boundary);
    long delay=Protection.nextStart(this);
    if (delay>0) main.postDelayed(boundary,delay);
  }
  static void recheck() {
    if (live!=null && !live.pendingPackage.isEmpty()) live.queue();
  }
  @Override protected void onServiceConnected() {
    super.onServiceConnected();
    live=this;
    restore();
    ServiceHealthManager.connected(this);
  }
  static boolean connected() {
    try { return live!=null && live.getServiceInfo()!=null; }
    catch(RuntimeException unavailable) { return false; }
  }
  static void restore() {
    if(live==null) return;
    try { live.refreshRules(); }
    catch(RuntimeException e) {
      live.issue="Android could not refresh protection. Check Accessibility.";
      ServiceHealthManager.event(live,"Subscription unavailable");
    }
  }
  private void refreshRules() {
    subscribe();
    schedule();
    if (Protection.enabled(this,"web") && Protection.settings(this).adult) Protection.load(this);
  }
  private void queue() {
    if (queued) return;
    queued=true;
    main.postDelayed(inspect,Math.max(65,nextScan-SystemClock.uptimeMillis()));
  }

  @Override public void onAccessibilityEvent(AccessibilityEvent event) {
    String pkg=String.valueOf(event.getPackageName());
    if (live!=this) return;
    if (!ScreenDetector.watches(this,pkg) && !(Protection.SNAP.equals(pkg)&&probing())) return;
    pendingPackage=pkg;
    pendingWindow=event.getWindowId();
    queue();
  }

  private Protection.Hit detect(AccessibilityNodeInfo root,String pkg) {
    String key=ScreenDetector.key(pkg);
    if (key==null) return null;
    if ("snap".equals(key)) {
      if (!Protection.enabled(this,"snap") || probing()) {
        String found=ScreenDetector.snap(root);
        // Returning via the camera should not erase the last positive check.
        // Always apply policy to the live result, never to this diagnostic.
        if (probing() && (Protection.app(found)!=null || Protection.app(snapResult)==null)) snapResult=found;
        if (!Protection.enabled(this,"snap")) {
          Protection.Hit hit=Protection.app(found);
          return hit!=null && Protection.enabled(this,hit.key)?hit:null;
        }
      }
      return Protection.app(key);
    }
    if ("web".equals(key)) {
      DomainRules.Address address=ScreenDetector.address(root,pkg);
      if (address==null) return null;
      barSeen=true;
      return Protection.site(this,address);
    }
    return isViewer(root,pkg)?Protection.app(key):null;
  }

  private void checkViewer() {
    queued=false;
    nextScan=SystemClock.uptimeMillis()+320;
    String pkg=pendingPackage;
    boolean probingSnap=Protection.SNAP.equals(pkg) && probing();
    if (!probingSnap && (!ScreenDetector.watches(this,pkg) || !Protection.active(this))) return;
    if (!getSystemService(PowerManager.class).isInteractive() ||
        getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
    try {
      AccessibilityNodeInfo root=getRootInActiveWindow();
      if (root==null) return;
      Protection.Hit hit;
      try {
        if (!sameWindow(root,pkg)) return;
        hit=detect(root,pkg);
      } finally { root.recycle(); }
      if (hit==null || !Protection.active(this) || Protection.allowed(hit)) return;
      AccessibilityNodeInfo current=getRootInActiveWindow();
      if (current==null) return;
      try {
        if (!sameWindow(current,pkg)) return;
        // Tabs and URLs can change in the same Android window.
        if (("web".equals(hit.key) || "snap".equals(ScreenDetector.key(pkg))) && !hit.same(detect(current,pkg))) return;
      } finally { current.recycle(); }
      nextScan=SystemClock.uptimeMillis()+1500;
      int action="snap".equals(hit.key)?GLOBAL_ACTION_HOME:GLOBAL_ACTION_BACK;
      if (!performGlobalAction(action)) {issue="Android could not leave the detected screen.";return;}
      count(this,hit.key);
      issue="";
      if (Protection.settings(this).banner) showPanel(hit);
    } catch (RuntimeException unavailable) {
      issue="Android could not inspect this window. Retry with the app in full screen.";
    }
  }
  private boolean sameWindow(AccessibilityNodeInfo node,String pkg) {
    return node.getWindowId()==pendingWindow && pkg.equals(String.valueOf(node.getPackageName()));
  }

  private void showPanel(Protection.Hit hit) {
    hidePanel();
    WindowManager.LayoutParams params=new WindowManager.LayoutParams(-1,-1,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_SECURE,
        PixelFormat.TRANSLUCENT);
    try {
      ProtectionPanel view=new ProtectionPanel(this,hit,false,clearPanel);
      getSystemService(WindowManager.class).addView(view,params);
      panel=view;
      main.postDelayed(timeout,14000);
    } catch (RuntimeException unavailable) {
      issue="Overlay unavailable. Protection still requests Back or Home.";
      Toast.makeText(this,"Life OS · "+hit.reason,Toast.LENGTH_SHORT).show();
    }
  }
  private void hidePanel() {
    main.removeCallbacks(timeout);
    if(panel==null)return;
    try { getSystemService(WindowManager.class).removeView(panel); }
    catch(RuntimeException alreadyDetached) { /* Android removed it */ }
    panel=null;
  }
  @Override public void onInterrupt() {
    main.removeCallbacks(inspect);
    queued=false;
    hidePanel();
  }
  private void detach(String reason) {
    main.removeCallbacksAndMessages(null);
    onInterrupt();
    pendingPackage="";
    probeUntil=0;
    if (live==this) {
      live=null;
      ServiceHealthManager.disconnected(this,reason);
    }
  }
  @Override public boolean onUnbind(Intent intent) {
    detach("Accessibility unbound");
    return super.onUnbind(intent);
  }
  @Override public void onDestroy() {
    detach("Accessibility destroyed");
    super.onDestroy();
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

}
