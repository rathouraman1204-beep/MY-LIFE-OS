package life.os.mobile;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.location.Location;
import android.os.SystemClock;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.json.*;

// Only the OS receives coordinates. The private receiver never writes attendance.
public final class Places extends BroadcastReceiver {
  static final String ACTION = "life.os.mobile.place.";
  private static final int WORK = 72, HOME = 73;
  static boolean foreground;
  static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("places", Context.MODE_PRIVATE);
  }
  static boolean precise(Context c) {
    return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
  }
  private static boolean background(Context c) {
    return Build.VERSION.SDK_INT < 29 || c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
  }
  private static boolean gpsOn(Context c) {
    return Build.VERSION.SDK_INT < 28 || c.getSystemService(LocationManager.class).isLocationEnabled();
  }

  static String status(Context c) throws JSONException {
    SharedPreferences p = prefs(c);
    NotificationManager nm = c.getSystemService(NotificationManager.class);
    AlertSounds.channels(nm);
    return new JSONObject().put("requested",p.getBoolean("enabled",false))
        .put("gps",gpsOn(c)).put("precise",precise(c)).put("background",background(c))
        .put("alerts",nm.areNotificationsEnabled())
        .put("work",nm.getNotificationChannel(Timers.WORK).getImportance()!=NotificationManager.IMPORTANCE_NONE)
        .put("home",nm.getNotificationChannel(Timers.HOME).getImportance()!=NotificationManager.IMPORTANCE_NONE)
        .put("registered",p.getBoolean("registered",false))
        .put("passive",p.getBoolean("passive",false)).toString();
  }

  static boolean enabled(Context c) {
    return prefs(c).getBoolean("enabled",false) && precise(c) && background(c)
        && c.getSystemService(NotificationManager.class).areNotificationsEnabled();
  }

  static String toggle(Activity c, boolean enable) {
    if (enable && !gpsOn(c)) {
      c.startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
      return "permission";
    }
    if (enable && !precise(c)) {
      c.requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION},7);
      return "permission";
    }
    if (enable && Build.VERSION.SDK_INT >= 33 &&
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      c.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},8);
      return "permission";
    }
    if (enable && (!background(c) || !c.getSystemService(NotificationManager.class).areNotificationsEnabled())) {
      if (Build.VERSION.SDK_INT == 29 && !background(c))
        c.requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION},9);
      else c.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+c.getPackageName())));
      return "permission";
    }
    prefs(c).edit().putBoolean("enabled",enable).apply();
    register(c);
    return !enable ? "off" : enabled(c) && (prefs(c).getBoolean("registered",false)
        || prefs(c).getBoolean("passive",false)) ? "on" : "unavailable";
  }

  static void configure(Context c, JSONObject snapshot) throws JSONException {
    SharedPreferences p=prefs(c);
    String before=p.getString("sites","{}");
    JSONObject sites=new JSONObject();
    for(String name:new String[]{"work","home"}) {
      JSONObject place=snapshot.optJSONObject(name);
      if (place!=null) sites.put(name,new JSONObject().put("id",place.getString("id"))
          .put("latitude",place.getDouble("latitude")).put("longitude",place.getDouble("longitude")));
    }
    String after=sites.toString();
    p.edit().putString("sites",after).putString("dates",snapshot.getJSONArray("dates").toString())
      .putString("timezone",snapshot.getString("timezone")).putBoolean("working",snapshot.getBoolean("working")).apply();
    if (!before.equals(after)) {
      p.edit().remove("homeDay").apply();
      register(c);
    }
  }

  private static PendingIntent fence(Context c,String name) {
    // LocationManager fills in KEY_PROXIMITY_ENTERING on this explicit broadcast.
    return PendingIntent.getBroadcast(c,0,new Intent(c,Places.class).setAction(ACTION+name),
      PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT>=31 ? PendingIntent.FLAG_MUTABLE : 0));
  }

  static void register(Context c) {
    LocationManager lm=c.getSystemService(LocationManager.class);
    SharedPreferences p=prefs(c);
    p.edit().remove("pending").remove("homePending").remove("lastWorkAt").apply();
    boolean success=true, requested=false, passive=false;
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    nm.cancel(WORK);
    nm.cancel(HOME);
    for (String name:new String[]{"work","home"}) {
      PendingIntent pi=fence(c,name);
      try {
        lm.removeProximityAlert(pi);
        JSONObject site=new JSONObject(p.getString("sites","{}")).optJSONObject(name);
        if (!enabled(c) || site==null) continue;
        requested=true;
        lm.addProximityAlert(site.getDouble("latitude"),site.getDouble("longitude"),150f,-1,pi);
      } catch (RuntimeException | JSONException e) {
        success=false;
        pi.cancel();
      }
    }
    // Reuse fixes generated by Android and other apps. No continuous GPS service.
    PendingIntent updates=fence(c,"passive");
    try {
      lm.removeUpdates(updates);
      if (requested) {
        lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER,60000L,25f,updates);
        passive=true;
      }
    } catch (RuntimeException unavailable) { updates.cancel(); }
    p.edit().putBoolean("registered",requested && success).putBoolean("passive",passive).apply();
  }

  private static PendingIntent open(Context c,String id,boolean yes) {
    Intent i=new Intent(c,MainActivity.class).setAction(Timers.ACTION+"open")
        .setData(Uri.fromParts("lifeos","place",id))
        .putExtra("placeId",id).putExtra("yes",yes).putExtra("route","/work");
    return PendingIntent.getActivity(c,yes?76:75,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  }

  // Only an unexpired, one-use nonce from our own private notification may confirm.
  static String consume(Context c,Intent i,String siteId) throws JSONException {
    if (i==null || !enabled(c)) return "";
    SharedPreferences p=prefs(c);
    JSONObject pending=new JSONObject(p.getString("pending","{}"));
    if (!siteId.equals(pending.optString("site")) || !pending.optString("id").equals(i.getStringExtra("placeId"))) return "";
    p.edit().remove("pending").apply();
    if(System.currentTimeMillis()-pending.getLong("at")>900000L) return "";
    return pending.put("yes",i.getBooleanExtra("yes",false)).toString();
  }

  @Override public void onReceive(Context c,Intent i) {
    String action=i.getAction();
    if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
      register(c);
      return;
    }
    if (!enabled(c) || !gpsOn(c)) return;
    if ((ACTION+"passive").equals(action)) {
      Location fix=i.getParcelableExtra(LocationManager.KEY_LOCATION_CHANGED);
      if (fix==null || !fix.hasAccuracy() || fix.isFromMockProvider()) return;
      long age=SystemClock.elapsedRealtime()-fix.getElapsedRealtimeNanos()/1000000L;
      try {
        JSONObject sites=new JSONObject(prefs(c).getString("sites","{}"));
        for (String name:new String[]{"work","home"}) {
          JSONObject site=sites.optJSONObject(name);
          if (site==null) continue;
          float[] result=new float[1];
          Location.distanceBetween(fix.getLatitude(),fix.getLongitude(),site.getDouble("latitude"),
              site.getDouble("longitude"),result);
          Boolean inside=PlaceReading.classify(result[0],fix.getAccuracy(),age);
          if (inside!=null) prompt(c,"home".equals(name),inside,true);
        }
      } catch (JSONException | IllegalArgumentException ignored) {}
      return;
    }
    boolean home=(ACTION+"home").equals(action);
    if ((!home && !(ACTION+"work").equals(action)) || !i.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING)) return;
    prompt(c,home,i.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING,false),false);
  }

  private static void prompt(Context c,boolean home,boolean inside,boolean passive) {
    SharedPreferences p=prefs(c);
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    try {
      JSONObject site=new JSONObject(p.getString("sites","{}")).optJSONObject(home?"home":"work");
      if (site==null) return;
      if (home && inside && p.contains("homePending") && System.currentTimeMillis()-p.getLong("homeAt",0)<900000L) return;
      if (!home) {
        if (inside==p.getBoolean("working",false)) {
          p.edit().remove("lastWorkAt").remove("pending").apply();
          nm.cancel(WORK);
          return;
        }
        // A passive fix may corroborate a crossing but should not keep asking
        // after dismissal. Only a new crossing or a changed shift re-arms it.
        long last=p.getLong("lastWorkAt",0);
        boolean same=p.getBoolean("lastWorkInside",false)==inside;
        if ((passive && same && last>0) || PlaceReading.repeat(inside,p.getBoolean("lastWorkInside",false),
            last,System.currentTimeMillis())) return;
      }
      if (foreground) return;
      NotificationChannel channel=nm.getNotificationChannel(home?Timers.HOME:Timers.WORK);
      if (channel!=null && channel.getImportance()==NotificationManager.IMPORTANCE_NONE) return;
      nm.cancel(home?HOME:WORK);
      p.edit().remove(home ? "homePending" : "pending").apply();
      if (home) {
        if (!inside) return;
        LocalDate today=LocalDate.now(ZoneId.of(p.getString("timezone","Asia/Kolkata")));
        if (today.toString().equals(p.getString("homeDay",""))) return;
        JSONArray dates=new JSONArray(p.getString("dates","[]"));
        boolean due=false;
        for (int j=0;j<dates.length();j++) if(today.minusDays(1).toString().equals(dates.optString(j))) due=true;
        if (!due) return;
      }
      AlertSounds.channels(nm);
      Notification.Builder n=new Notification.Builder(c,home ? Timers.HOME : Timers.WORK).setSmallIcon(R.drawable.timer)
          .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
          .setContentTitle(home?"Welcome home":inside?"At work? Check in?":"Leaving work? Check out?")
          .setContentText(home?"Review yesterday’s unfinished tasks.":"Confirm attendance or dismiss to skip.");
      if(home) {
        String nonce=UUID.randomUUID().toString();
        p.edit().putString("homePending",nonce).putLong("homeAt",System.currentTimeMillis()).apply();
        Intent review=new Intent(c,MainActivity.class).setAction(Timers.ACTION+"open")
            .putExtra("route","/planning/daily").putExtra("homeId",nonce);
        n.setTimeoutAfter(900000L).setContentIntent(PendingIntent.getActivity(c,74,review,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
      } else {
        String id=UUID.randomUUID().toString();
        JSONObject pending=new JSONObject().put("id",id).put("site",site.getString("id"))
            .put("at",System.currentTimeMillis()).put("inside",inside);
        p.edit().putString("pending",pending.toString()).apply();
        n.setTimeoutAfter(900000L).setContentIntent(open(c,id,false))
          .addAction(0,inside?"Yes, check in":"Yes, check out",open(c,id,true));
      }
      nm.notify(home?HOME:WORK,n.build());
      if (home) p.edit().putString("homeDay",LocalDate.now(ZoneId.of(p.getString("timezone","Asia/Kolkata"))).toString()).apply();
      else p.edit().putLong("lastWorkAt",System.currentTimeMillis())
          .putBoolean("lastWorkInside",inside).apply();
    } catch(RuntimeException | JSONException e) {
      android.util.Log.w("LifeOS","Unable to show saved place prompt");
    }
  }
}
