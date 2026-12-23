package life.os.mobile;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.os.*;
import android.util.Log;
import org.json.*;

/** Serialized on the main thread, including work submitted by ProtectionWorker.
 * The log contains only fixed lifecycle labels and timestamps, never screen data. */
final class ServiceHealthManager {
  private static final String TAG="LifeProtection";
  private static final long ALERT_DELAY=6*60*60_000L;
  private static final Handler main=new Handler(Looper.getMainLooper());
  private static Runnable pending;
  private static boolean exitRead;
  private static long startingUntil;
  private static SharedPreferences state(Context c) { return c.getSharedPreferences("protection_health",0); }
  static boolean selected(Context c) {
    for(String key:Protection.KEYS) if(Protection.enabled(c,key)) return true;
    return false;
  }
  static boolean wanted(Context c) { return state(c).getBoolean("monitor",false); }
  static boolean eligible(Context c) {
    return wanted(c) && selected(c) && observe(c)==PermissionManager.Access.GRANTED
        && PermissionManager.foreground(c) && PermissionManager.notifications(c);
  }
  static void broadcast(Context c) {
    c.sendBroadcast(new Intent(Timers.ACTION+"changed").setPackage(c.getPackageName()));
  }
  static void event(Context c,String label) {
    Log.i(TAG,label);
    SharedPreferences p=state(c);
    JSONArray history=new JSONArray();
    try {
      JSONArray old=new JSONArray(p.getString("events","[]"));
      for (int i=Math.max(0,old.length()-11);i<old.length();i++) history.put(old.get(i));
      history.put(new JSONObject().put("at",System.currentTimeMillis()).put("label",label));
      p.edit().putString("events",history.toString()).apply();
    } catch(JSONException badHistory) { p.edit().remove("events").apply(); }
  }
  static void readExit(Context c) {
    if (exitRead || Build.VERSION.SDK_INT<30) return;
    exitRead=true;
    try {
      for (ApplicationExitInfo info:c.getSystemService(ActivityManager.class)
          .getHistoricalProcessExitReasons(c.getPackageName(),0,8)) {
        if (!c.getPackageName().equals(info.getProcessName())) continue;
        recordExit(c,info.getTimestamp(),info.getReason());
        break;
      }
    } catch(RuntimeException unavailable) { Log.i(TAG,"Exit history unavailable"); }
  }
  static void recordExit(Context c,long at,int reason) {
    SharedPreferences p=state(c);
    if(at<=p.getLong("exitAt",0)) return;
    boolean unexpected=true;
    String why;
    switch (reason) {
      case ApplicationExitInfo.REASON_CRASH: why="App crash"; break;
      case ApplicationExitInfo.REASON_CRASH_NATIVE: why="Native crash"; break;
      case ApplicationExitInfo.REASON_ANR: why="App stopped responding"; break;
      case ApplicationExitInfo.REASON_LOW_MEMORY: why="Low memory"; break;
      case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: why="Resource limit"; break;
      case ApplicationExitInfo.REASON_SIGNALED: why="System signal"; break;
      case ApplicationExitInfo.REASON_USER_REQUESTED:
      case ApplicationExitInfo.REASON_USER_STOPPED:
        why="User stop reported by Android";
        unexpected=false;
        if(wanted(c) && at>=p.getLong("enabledAt",0)) disable(c);
        break;
      case ApplicationExitInfo.REASON_PACKAGE_UPDATED: why="App updated";unexpected=false;break;
      case ApplicationExitInfo.REASON_PERMISSION_CHANGE: why="Permissions changed";unexpected=false;break;
      default: why="Other or unknown";unexpected=false;
    }
    SharedPreferences.Editor e=p.edit().putLong("exitAt",at).putString("exitReason",why);
    if (unexpected) e.putLong("unexpected",at).putString("unexpectedReason",why);
    e.apply();
  }
  // Remember the first observation per outage even without the optional
  // monitor. Android gives us a setting, not the time or cause of a change.
  private static PermissionManager.Access observe(Context c) {
    PermissionManager.Access access=PermissionManager.accessState(c);
    SharedPreferences p=state(c);
    boolean previouslyGranted=p.getBoolean("wasGranted",false) || p.getLong("connectedAt",0)>0;
    boolean off=p.getBoolean("observedOff",false);
    if(access==PermissionManager.Access.GRANTED && (!previouslyGranted || off)) {
      p.edit().putBoolean("wasGranted",true).putBoolean("observedOff",false).apply();
      if(off) event(c,"Access observed on again");
    } else if(access==PermissionManager.Access.OFF && previouslyGranted && !off) {
      p.edit().putBoolean("observedOff",true).putLong("accessOffAt",System.currentTimeMillis()).apply();
      event(c,"Accessibility observed off");
    }
    return access;
  }

  static void connected(Context c) {
    readExit(c);
    cancelPending();
    state(c).edit().putLong("connectedAt",System.currentTimeMillis()).apply();
    observe(c);
    event(c,"Accessibility connected");
    OverlayService.changed();
    if (OverlayService.running() || !wanted(c)) OverlayService.clearAlert(c);
    else if (eligible(c) && (Build.VERSION.SDK_INT<31 || PermissionManager.exempt(c))) {
      // A confirmed system rebind can restore an opted-in monitor only under a
      // supported FGS exemption. No restart from an ordinary background worker.
      start(c,false);
    } else delayed(c);
    broadcast(c);
  }
  static void disconnected(Context c,String reason) {
    event(c,reason);
    observe(c);
    state(c).edit().putLong("lostAt",System.currentTimeMillis()).apply();
    OverlayService.changed();
    broadcast(c);
    if(wanted(c) && !OverlayService.running()) delayed(c);
  }
  static void stopped(Context c) {
    state(c).edit().putLong("lastStop",System.currentTimeMillis()).apply();
    event(c,"Monitor stopped");
    if(wanted(c)) delayed(c);
    broadcast(c);
  }
  private static void cancelPending() {
    if(pending!=null) main.removeCallbacks(pending);
    pending=null;
  }
  private static void delayed(Context c) {
    cancelPending();
    Context app=c.getApplicationContext();
    pending=()->check(app,false);
    main.postDelayed(pending,20000);
  }
  static void rulesChanged(Context c) {
    if(!selected(c) && wanted(c)) disable(c);
  }
  static void disable(Context c) {
    cancelPending();
    startingUntil=0;
    state(c).edit().putBoolean("monitor",false).remove("next").remove("failed").remove("lastAlert").apply();
    ProtectionWorker.schedule(c,false);
    c.stopService(new Intent(c,OverlayService.class));
    OverlayService.clearAlert(c);
    event(c,"Monitor disabled");
    broadcast(c);
  }
  static void enable(Activity a) {
    readExit(a);
    if(a.isFinishing() || !selected(a) || !PermissionManager.access(a) ||
        !PermissionManager.foreground(a) || !PermissionManager.notifications(a)) return;
    state(a).edit().putBoolean("monitor",true).putLong("enabledAt",System.currentTimeMillis()).apply();
    ProtectionWorker.schedule(a,true);
    start(a,true);
  }
  static void restore(Context c,String label) {
    readExit(c);
    if (!wanted(c) || !selected(c)) return;
    event(c,label);
    ProtectionWorker.schedule(c,true);
    // BOOT_COMPLETED and MY_PACKAGE_REPLACED allow specialUse starts where supported.
    if (eligible(c)) start(c,false);
    else delayed(c);
  }
  static long delay(int failures) {
    return Math.min(3600000L,60000L << Math.max(0,Math.min(6,failures-1)));
  }
  private static void start(Context c,boolean request) {
    if (OverlayService.running() || SystemClock.elapsedRealtime()<startingUntil) return;
    SharedPreferences p=state(c);
    if(System.currentTimeMillis()<p.getLong("next",0)) {
      event(c,"Monitor retry cooling down");
      return;
    }
    startingUntil=SystemClock.elapsedRealtime()+10000;
    if(!request) p.edit().putInt("attempts",p.getInt("attempts",0)+1).apply();
    try {
      c.startForegroundService(new Intent(c,OverlayService.class));
    } catch(RuntimeException blocked) { denied(c); }
  }
  static void started(Context c) {
    startingUntil=0;
    state(c).edit().remove("next").remove("failed").apply();
    if (FeedBlocker.connected()) OverlayService.clearAlert(c);
    broadcast(c);
  }
  static void denied(Context c) {
    startingUntil=0;
    SharedPreferences p=state(c);
    int failures=p.getInt("failed",0)+1;
    p.edit().putInt("failed",failures).putLong("next",System.currentTimeMillis()+delay(failures)).apply();
    event(c,"Foreground start restricted");
    warn(c,"Open Life OS to resume the background monitor.");
    broadcast(c);
  }
  private static void warn(Context c,String reason) {
    SharedPreferences p=state(c);
    long now=System.currentTimeMillis(),last=p.getLong("lastAlert",0);
    if(last>0 && now>=last && now-last<ALERT_DELAY) return;
    if(!PermissionManager.notifications(c)) return;
    p.edit().putLong("lastAlert",now).apply();
    OverlayService.alert(c,reason);
  }

  // Fresh starts require a visible app, an eligible restore broadcast or an exempt rebind.
  // A background worker can refresh a live binding but never enable accessibility.
  static void check(Context c,boolean visible) {
    readExit(c);
    if(!wanted(c)) return;
    if(!selected(c)) { disable(c); return; }
    PermissionManager.Access permission=observe(c);
    if(permission==PermissionManager.Access.UNKNOWN) {
      // Missing settings during startup or a provider failure do not prove revocation.
      if(!visible) warn(c,"Android could not verify Accessibility. Open Life OS to check.");
      return;
    }
    if(permission==PermissionManager.Access.OFF) {
      disable(c);
      if(!visible) warn(c,"Accessibility is off. Review settings if you still want protection.");
      return;
    }
    // Keep the access decision from this check. A second settings read may
    // be unavailable and must not be mistaken for revoked permission.
    if(!PermissionManager.foreground(c) || !PermissionManager.notifications(c)) {
      disable(c);
      event(c,"Monitor permission unavailable");
      return;
    }
    if(!OverlayService.running() && visible) start(c,false);
    if(FeedBlocker.connected() && !FeedBlocker.ready()) FeedBlocker.restore();
    if(!FeedBlocker.ready()) {
      if(!visible) warn(c,"Accessibility is enabled but protection is unavailable. Tap to check the connection.");
      return;
    }
    if(!OverlayService.running() && !visible) warn(c,"Open Life OS to resume the background monitor.");
    else OverlayService.clearAlert(c);
  }
  static void periodic(Context c) {
    readExit(c);
    if(!wanted(c)) return;
    state(c).edit().putLong("checkedAt",System.currentTimeMillis()).apply();
    if(FeedBlocker.connected() && PermissionManager.access(c)) FeedBlocker.restore();
    check(c,false);
    broadcast(c);
  }
  static JSONObject status(Context c) throws JSONException {
    SharedPreferences p=state(c);
    PermissionManager.Access permission=observe(c);
    boolean access=permission==PermissionManager.Access.GRANTED;

    boolean revoked=permission==PermissionManager.Access.OFF &&
        (p.getBoolean("wasGranted",false)||p.getLong("connectedAt",0)>0);
    String label=access?"Granted":permission==PermissionManager.Access.UNKNOWN?"Unverified":revoked?"Revoked":"Off";
    boolean unavailable=permission==PermissionManager.Access.UNKNOWN || (FeedBlocker.connected()&&!FeedBlocker.ready());
    String diagnosis="";
    if(permission==PermissionManager.Access.UNKNOWN) diagnosis="Android did not return your Accessibility settings. Unlock the phone and check again.";
    else if(revoked) diagnosis="Android reports that Life OS access is off. Only you can grant it again.";
    else if(access && !FeedBlocker.ready()) {
      String last=p.getString("exitReason","");
      boolean crashed=p.getLong("exitAt",0)>=p.getLong("connectedAt",0) &&
          (last.contains("crash") || last.contains("responding"));
      diagnosis=crashed?"Android reported "+last.toLowerCase(java.util.Locale.ROOT)+". Check the service connection and recent events.":
          "No usable Accessibility connection. Check the switch in Settings and reopen Life OS.";
    } else if("Display failed".equals(FeedBlocker.overlayStatus())) diagnosis="Android rejected the panel. Back or Home may still work. Check Accessibility and try again in full screen.";
    else if(wanted(c) && !OverlayService.running()) diagnosis="The background monitor is not running. Check notification access and tap Start monitor.";
    else if(access && c.getSystemService(PowerManager.class).isPowerSaveMode()) diagnosis="Battery saver is on. Android may delay background checks.";
    String recovery=!wanted(c)?"Monitor off":p.getLong("next",0)>System.currentTimeMillis()?"Cooling down":
        !OverlayService.running()?"Awaiting start":FeedBlocker.ready()?"Connected":"Check required";
    return new JSONObject().put("access",access).put("accessState",label).put("diagnosis",diagnosis)
        .put("unavailable",unavailable).put("overlay",FeedBlocker.overlayStatus())
        .put("accessOffAt",p.getLong("accessOffAt",0))
        .put("lastStop",p.getLong("lastStop",0)).put("recovery",recovery)
        .put("notifications",PermissionManager.notifications(c)).put("exempt",PermissionManager.exempt(c))
        .put("saver",c.getSystemService(PowerManager.class).isPowerSaveMode())
        .put("restricted",Build.VERSION.SDK_INT>=28 && c.getSystemService(ActivityManager.class).isBackgroundRestricted())
        .put("boot",PermissionManager.granted(c,Manifest.permission.RECEIVE_BOOT_COMPLETED))
        .put("foreground",PermissionManager.foreground(c)).put("running",OverlayService.running())
        .put("monitor",wanted(c)).put("watchError",p.getBoolean("watchError",false))
        .put("manufacturer",Build.MANUFACTURER).put("device",Build.MODEL).put("family",OEMCompatibilityManager.family())
        .put("android",Build.VERSION.RELEASE).put("connectedAt",p.getLong("connectedAt",0))
        .put("lostAt",p.getLong("lostAt",0)).put("exitAt",p.getLong("exitAt",0))
        .put("exitReason",p.getString("exitReason","")).put("unexpected",p.getLong("unexpected",0))
        .put("unexpectedReason",p.getString("unexpectedReason","")).put("checkedAt",p.getLong("checkedAt",0))
        .put("attempts",p.getInt("attempts",0)).put("retryAt",p.getLong("next",0))
        .put("events",new JSONArray(p.getString("events","[]")));
  }
  static void watchError(Context c,boolean failed) {
    state(c).edit().putBoolean("watchError",failed).apply();
  }
}
