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
  private boolean queued, barSeen, retried, subscribed, receiverRegistered;
  private long browserUntil;
  private String browserCheck="", snapDetail="", overlay="No attempt yet";
  private final BroadcastReceiver screen=new BroadcastReceiver() {
    @Override public void onReceive(Context context,Intent intent) {
      if(live!=FeedBlocker.this) return;
      if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) onInterrupt();
      else if(Intent.ACTION_USER_PRESENT.equals(intent.getAction())) {
        restore();
        recheck();
      }
    }
  };
  private ProtectionPanel panel;
  private final Runnable inspect = this::checkViewer;
  private final Runnable clearPanel = this::hidePanel;
  private final Runnable timeout = ()->{ if(panel!=null) panel.dismiss(); };
  private final Runnable boundary = ()->{ schedule(); recheck(); };
  private final Runnable endProbe = () -> {
    finishProbe("complete");
    restore();
    ServiceHealthManager.broadcast(this);
  };

  // A single opt-in snapshot survives a lost binding. Never use this for
  // enforcement. Persist only fixed labels, counts and the check start time.
  private static SharedPreferences snapshot(Context c) {
    return c.getSharedPreferences("snap_check",Context.MODE_PRIVATE);
  }
  private void finishProbe(String phase) {
    if(probeUntil==0) return;
    probeUntil=0;
    main.removeCallbacks(endProbe);
    snapshot(this).edit().putString("phase",phase)
        .putString("result",snapResult).putString("detail",snapDetail).apply();
  }
  private void recordProbe(String result,String detail) {
    if(!probing()) return;
    boolean changed=!result.equals(snapResult) || snapDetail.startsWith("No Snapchat");
    snapResult=result;
    snapDetail=detail;
    // Do not write preferences for every scroll or layout change.
    if(changed) snapshot(this).edit().putString("result",result).putString("detail",detail).apply();
  }

  static SharedPreferences prefs(Context c) { return Protection.prefs(c); }
  static void count(Context c,String key) { Protection.count(c,key); }

  static String status(Context c) throws JSONException {
    FeedBlocker service=live;
    JSONObject health=ServiceHealthManager.status(c);
    SharedPreferences last=snapshot(c);
    if(service!=null && service.probing() && "Revoked".equals(health.optString("accessState"))) {
      service.finishProbe("interrupted");
    }
    if(service!=null && service.probeUntil>0 && !service.probing()) {
      // Handler time excludes deep sleep. Expire by elapsed time on resume.
      service.finishProbe("complete");
      restore();
    }
    boolean running=service!=null && service.probing();
    String phase=last.getString("phase","");
    if(!running && "running".equals(phase)) {
      // A new process has no active check, even if Android skipped onDestroy.
      phase="interrupted";
      last.edit().putString("phase",phase).apply();
    }
    return Protection.status(c).put("connected",connected() && health.getBoolean("access"))
        .put("health",health)
        .put("probe",running).put("snapPhase",phase).put("snapAt",last.getLong("at",0))
        .put("snapResult",running?service.snapResult:last.getString("result","unchecked"))
        .put("barSeen",service!=null && service.barSeen)
        .put("snapDetail",running?service.snapDetail:last.getString("detail",""))
        .put("browserProbe",service!=null && service.testingBrowser())
        .put("browserCheck",service==null?"":service.browserCheck)
        .put("issue",service!=null?service.issue:"").toString();
  }
  static String configure(Context c,JSONObject value) throws JSONException {
    try { Protection.save(c,value); }
    catch (IllegalArgumentException invalid) {
      return new JSONObject().put("error",invalid.getMessage()).toString();
    }
    if (live!=null) {
      live.issue="";
      if(!Protection.enabled(c,"web")) {
        live.browserUntil=0;
        live.browserCheck="";
        live.barSeen=false;
      }
      live.hidePanel();
      restore();
      recheck();
    }
    ServiceHealthManager.rulesChanged(c);
    return status(c);
  }
  static String probe(Context c) throws JSONException {
    if (connected() && PermissionManager.access(c)) {
      live.snapResult="waiting";
      live.snapDetail="No Snapchat event yet.";
      snapshot(c).edit().clear().putString("phase","running").putLong("at",System.currentTimeMillis())
          .putString("result",live.snapResult).putString("detail",live.snapDetail).apply();
      live.probeUntil=SystemClock.elapsedRealtime()+60000;
      live.main.removeCallbacks(live.endProbe);
      live.main.postDelayed(live.endProbe,60000);
      restore();
    }
    return status(c);
  }
  static String browserProbe(Context c) throws JSONException {
    if(live!=null && Protection.enabled(c,"web")) {
      live.browserUntil=SystemClock.elapsedRealtime()+60000;
      live.browserCheck="No supported browser event yet.";
      restore();
    }
    return status(c);
  }
  private boolean testingBrowser(){return SystemClock.elapsedRealtime()<browserUntil;}
  private boolean probing() { return SystemClock.elapsedRealtime()<probeUntil; }
  private void subscribe() {
    AccessibilityServiceInfo info=getServiceInfo();
    if (info==null) {subscribed=false;return;}
    List<String> packages=new ArrayList<>();
    if (Protection.enabled(this,"reels")) packages.add(FeedRules.INSTAGRAM);
    if (Protection.enabled(this,"shorts")) packages.add(FeedRules.YOUTUBE);
    if (ScreenDetector.snapchat(this) || probing()) packages.add(Protection.SNAP);
    if (Protection.enabled(this,"web")) packages.addAll(ScreenDetector.BROWSERS.keySet());
    // An empty Android package filter would subscribe to every package.
    if(packages.isEmpty()) packages.add(getPackageName());
    info.packageNames=packages.toArray(new String[0]);
    info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
    info.eventTypes |= AccessibilityEvent.TYPE_VIEW_CLICKED | AccessibilityEvent.TYPE_VIEW_FOCUSED;
    setServiceInfo(info);
    subscribed=true;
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
    if(live!=null && live!=this) live.detach("Binding replaced");
    live=this;
    if(!receiverRegistered) {
      IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
      filter.addAction(Intent.ACTION_USER_PRESENT);
      try {
        if(Build.VERSION.SDK_INT>=33) registerReceiver(screen,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screen,filter);
        receiverRegistered=true;
      } catch(RuntimeException ignored) {ServiceHealthManager.event(this,"Unlock signal unavailable");}
    }
    restore();
    ServiceHealthManager.connected(this);
  }
  static boolean connected() {
    try { return live!=null && live.getServiceInfo()!=null; }
    catch(RuntimeException unavailable) { return false; }
  }
  static boolean ready() {return connected() && live.subscribed;}
  static String overlayStatus() {return live==null?"Needs connection":live.overlay;}
  static void restore() {
    if(live==null) return;
    try {
      live.refreshRules();
      if (live.subscribed && live.issue.startsWith("Android could not refresh")) live.issue="";
    }
    catch(RuntimeException e) {
      live.subscribed=false;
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
    if(probing() && Protection.SNAP.equals(pkg) && snapDetail.startsWith("No Snapchat"))
      recordProbe("waiting","Event received. Waiting for an accessible window.");
    if(testingBrowser() && ScreenDetector.BROWSERS.containsKey(pkg) && browserCheck.startsWith("No supported"))
      browserCheck="Browser event received. No readable window yet.";
    retried=false;
    if(queued && !pendingPackage.equals(pkg)) {
      main.removeCallbacks(inspect);
      queued=false;
    }
    pendingPackage=pkg;
    pendingWindow=event.getWindowId();
    queue();
  }

  private Protection.Hit detect(AccessibilityNodeInfo root,String pkg) {
    String key=ScreenDetector.key(pkg);
    if (key==null) return null;
    if ("snap".equals(key)) {
      if (!Protection.enabled(this,"snap") || probing()) {
        ScreenDetector.Observation scan=new ScreenDetector.Observation();
        String found=ScreenDetector.snap(root,scan);
        // Returning via the camera should not erase the last positive check.
        // Always apply policy to the live result, never to this diagnostic.
        if (probing() && (Protection.app(found)!=null || Protection.app(snapResult)==null)) {
          recordProbe(found,scan.nodes+" nodes · "+scan.ids+" with IDs · "+scan.selected+" selected"
              +(scan.conflict?" · conflicting signals":scan.signal.isEmpty()?"":" · "+scan.signal));
        }
        if (!Protection.enabled(this,"snap")) {
          Protection.Hit hit=Protection.app(found);
          return hit!=null && Protection.enabled(this,hit.key)?hit:null;
        }
      }
      return Protection.app(key);
    }
    if ("web".equals(key)) {
      ScreenDetector.Observation scan=new ScreenDetector.Observation();
      Protection.Settings settings=Protection.settings(this);
      DomainRules.Address address=ScreenDetector.address(root,pkg,scan,settings.safe,settings.keywords);
      if (address==null) {
        if(testingBrowser() && !browserCheck.startsWith("Domain received"))
          browserCheck=scan.editing?"Address still focused. Finish navigation and close the keyboard.":
              scan.bar?"Toolbar found. No usable domain.":"Browser event received. No visible supported address bar.";
        return null;
      }
      barSeen=true;
      Protection.Hit hit=Protection.site(this,address);
      if(testingBrowser() && !browserCheck.endsWith("Back requested.")) {
        browserCheck="Domain received · "+(!Protection.active(this)?"outside protection hours.":
            hit==null?"no blocking rule matched.":Protection.allowed(hit)?"temporary access.":"rule matched.");
      }
      return hit;
    }
    return isViewer(root,pkg)?Protection.app(key):null;
  }

  // One delayed retry covers a tab transition, initial null root or address
  // bar losing focus without another usable event. No scan loop while idle.
  private void retryLayout(String pkg) {
    if(retried || queued || (!Protection.SNAP.equals(pkg) && !ScreenDetector.BROWSERS.containsKey(pkg))) return;
    retried=true;
    queued=true;
    main.postDelayed(inspect,450);
  }
  private void checkViewer() {
    queued=false;
    nextScan=SystemClock.uptimeMillis()+320;
    String pkg=pendingPackage;
    boolean probingSnap=Protection.SNAP.equals(pkg) && probing();
    if(live!=this) return;
    boolean probingWeb=testingBrowser() && ScreenDetector.BROWSERS.containsKey(pkg);
    if (!probingWeb && !probingSnap && (!ScreenDetector.watches(this,pkg) || !Protection.active(this))) return;
    if (!getSystemService(PowerManager.class).isInteractive() ||
        getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
    try {
      AccessibilityNodeInfo root=getRootInActiveWindow();
      if (root==null) {retryLayout(pkg);return;}
      Protection.Hit hit;
      try {
        if (!sameWindow(root,pkg)) {retryLayout(pkg);return;}
        if (pendingWindow<0) pendingWindow=root.getWindowId();
        hit=detect(root,pkg);
      } finally { root.recycle(); }
      if(hit==null){retryLayout(pkg);return;}
      if (!Protection.active(this) || Protection.allowed(hit)) return;
      AccessibilityNodeInfo current=getRootInActiveWindow();
      if (current==null) {retryLayout(pkg);return;}
      try {
        if (!sameWindow(current,pkg)) return;
        // Tabs and URLs can change in the same Android window.
        if (("web".equals(hit.key) || "snap".equals(ScreenDetector.key(pkg))) && !hit.same(detect(current,pkg))) return;
      } finally { current.recycle(); }
      nextScan=SystemClock.uptimeMillis()+1500;
      int action="snap".equals(hit.key)?GLOBAL_ACTION_HOME:GLOBAL_ACTION_BACK;
      if (!performGlobalAction(action)) {issue="Android could not leave the detected screen.";return;}
      if(probingWeb) browserCheck="Domain received · rule matched · Back requested.";
      count(this,hit.key);
      issue="";
      if (Protection.settings(this).banner) showPanel(hit);
    } catch (RuntimeException unavailable) {
      issue="Android could not inspect this window. Retry with the app in full screen.";
    }
  }
  private boolean sameWindow(AccessibilityNodeInfo node,String pkg) {
    return (pendingWindow<0 || node.getWindowId()==pendingWindow) && pkg.equals(String.valueOf(node.getPackageName()));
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
      overlay="Displayed";
      main.postDelayed(timeout,14000);
    } catch (RuntimeException unavailable) {
      overlay="Display failed";
      ServiceHealthManager.event(this,"Panel display failed");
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
    subscribed=false;
    finishProbe(probing()?"interrupted":"complete");
    browserUntil=0;
    if(receiverRegistered) {
      try {unregisterReceiver(screen);} catch(IllegalArgumentException ignored) {}
      receiverRegistered=false;
    }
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
