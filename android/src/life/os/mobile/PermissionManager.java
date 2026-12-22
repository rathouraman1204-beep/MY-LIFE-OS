package life.os.mobile;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;

/** Access is an Android setting. The current system binding is checked separately. */
final class PermissionManager {
  static final int POST=74;
  enum Access { GRANTED, OFF, UNKNOWN }
  static boolean access(Context c) { return accessState(c)==Access.GRANTED; }
  static Access accessState(Context c) {
    try {
      String list=Settings.Secure.getString(c.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
      if(list==null) return Access.UNKNOWN;
      return contains(list,new ComponentName(c,FeedBlocker.class))?Access.GRANTED:Access.OFF;
    } catch (RuntimeException unavailable) { return Access.UNKNOWN; }
  }
  static boolean contains(String list,ComponentName service) {
    if (list!=null) for(String token:list.split(":"))
      if(service.equals(ComponentName.unflattenFromString(token))) return true;
    return false;
  }
  static boolean granted(Context c,String name) {
    return c.checkSelfPermission(name)==PackageManager.PERMISSION_GRANTED;
  }
  static boolean foreground(Context c) {
    return (Build.VERSION.SDK_INT<28 || granted(c,Manifest.permission.FOREGROUND_SERVICE))
        && (Build.VERSION.SDK_INT<34 || granted(c,Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE));
  }
  static boolean exempt(Context c) {
    return c.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(c.getPackageName());
  }
  static boolean notifications(Context c) {
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    NotificationChannel channel=nm.getNotificationChannel(OverlayService.CHANNEL);
    return nm.areNotificationsEnabled() && (channel==null || channel.getImportance()!=NotificationManager.IMPORTANCE_NONE)
        && (Build.VERSION.SDK_INT<33 || granted(c,Manifest.permission.POST_NOTIFICATIONS));
  }

  static String open(Activity a,String step) {
    Intent target;
    switch(step) {
      case "access":
        target=new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        break;
      case "battery":
        // No direct whitelist request. The user chooses the exemption in Android.
        target=new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
        break;
      case "notifications":
        if (Build.VERSION.SDK_INT>=33 && !granted(a,Manifest.permission.POST_NOTIFICATIONS)
            && (!Protection.prefs(a).getBoolean("postAsked",false) ||
                a.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
          Protection.prefs(a).edit().putBoolean("postAsked",true).apply();
          a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},POST);
          return "requested";
        }
        target=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE,a.getPackageName());
        break;
      case "app": target=appInfo(a); break;
      default: return "";
    }
    try { a.startActivity(target); return "opened"; }
    catch (RuntimeException unsupported) {
      try { a.startActivity(appInfo(a)); return "fallback"; }
      catch (RuntimeException missing) { return ""; }
    }
  }
  private static Intent appInfo(Context c) {
    return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+c.getPackageName()));
  }
}
