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
    cancelWork(c);
    p.edit().remove("homePending").remove("lastWorkAt").apply();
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
    // A low-power backup for phones that suspend proximity callbacks while idle.
    PendingIntent network=fence(c,"network");
    try {
      lm.removeUpdates(network);
      if (requested && lm.getAllProviders().contains(LocationManager.NETWORK_PROVIDER))
        lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER,300000L,75f,network);
    } catch (RuntimeException unavailable) { network.cancel(); }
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
    cancelWork(c);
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
    if ((ACTION+"followup").equals(action) || (ACTION+"skip").equals(action)) {
      try {
        JSONObject pending=new JSONObject(prefs(c).getString("pending","{}"));
        if (!pending.optString("id").equals(i.getStringExtra("placeId"))) return;
        if ((ACTION+"skip").equals(action)) {
          prefs(c).edit().putString("skipped",pending.getString("id")).apply();
          cancelWork(c);
        }
        else if (PlaceReading.remind(pending.getLong("at"),System.currentTimeMillis(),
            pending.getBoolean("inside"),prefs(c).getBoolean("working",false))) showWork(c,pending,true);
      } catch (JSONException | RuntimeException ignored) {}
      return;
    }
    if ((ACTION+"passive").equals(action) || (ACTION+"network").equals(action)) {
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

  private static PendingIntent signal(Context c,String action,String id) {
    Intent i=new Intent(c,Places.class).setAction(ACTION+action).putExtra("placeId",id);
    return PendingIntent.getBroadcast(c,77,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  }

  static void cancelWork(Context c) {
    prefs(c).edit().remove("pending").apply();
    c.getSystemService(AlarmManager.class).cancel(signal(c,"followup",""));
    c.getSystemService(NotificationManager.class).cancel(WORK);
  }

  static void workState(Context c,JSONObject state) throws JSONException {
    SharedPreferences p=prefs(c);
    boolean working=state.getBoolean("working");
    String completed=state.getString("completed");
    if (working==p.getBoolean("working",false) && completed.equals(p.getString("completed",""))) return;
    p.edit().putString("completed",completed).apply();
    cancelWork(c);
    p.edit().putBoolean("working",working).remove("lastWorkAt").apply();
  }

  private static void log(Context c,String site,String kind,boolean inside) throws JSONException {
    SharedPreferences p=prefs(c);
    JSONArray entries=new JSONArray(p.getString("history","[]"));
    for(int j=entries.length()-1;j>=0;j--){
      JSONObject previous=entries.getJSONObject(j);
      if(!site.equals(previous.optString("site"))) continue;
      if(previous.getBoolean("inside")==inside) return;
      break;
    }
    entries.put(new JSONObject().put("site",site).put("kind",kind)
        .put("inside",inside).put("at",System.currentTimeMillis()));
    while(entries.length()>24) entries.remove(0);
    p.edit().putString("history",entries.toString()).apply();
  }

  static String foregroundAlert(Context c,JSONObject visit) throws JSONException {
    if (!foreground || !enabled(c) || !gpsOn(c)) return "";
    SharedPreferences p=prefs(c);
    JSONObject site=new JSONObject(p.getString("sites","{}")).optJSONObject("work");
    if (site==null || !site.getString("id").equals(visit.getString("site"))
        || visit.getBoolean("inside")==p.getBoolean("working",false)) return "";
    JSONObject pending=new JSONObject(p.getString("pending","{}"));
    if (site.getString("id").equals(pending.optString("site")) &&
        PlaceReading.repeat(visit.getBoolean("inside"),pending.optBoolean("inside"),
            pending.optLong("at"),System.currentTimeMillis())) return pending.toString();
    showWork(c,visit,false);
    return "";
  }

  private static void showWork(Context c,JSONObject visit,boolean followup) throws JSONException {
    SharedPreferences p=prefs(c);
    boolean inside=visit.getBoolean("inside");
    String id=visit.getString("id");
    long now=System.currentTimeMillis(), age=now-visit.getLong("at");
    if (age<0 || age>=900000L) return;
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    AlertSounds.channels(nm);
    if (nm.getNotificationChannel(Timers.WORK).getImportance()==NotificationManager.IMPORTANCE_NONE) return;
    Notification.Builder n=new Notification.Builder(c,Timers.WORK).setSmallIcon(R.drawable.timer)
        .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
        .setContentTitle(inside?"At the office? Check in":"Left the office? Check out")
        .setContentText(followup?"Reminder · Confirm the detected time or skip.":"Tap Yes to confirm attendance, or skip this visit.")
        .setTimeoutAfter(900000L-age).setContentIntent(open(c,id,false))
        .addAction(0,inside?"Yes, check in":"Yes, check out",open(c,id,true))
        .addAction(0,"Skip",signal(c,"skip",id));
    if (!followup) {
      p.edit().putString("pending",visit.toString()).putLong("lastWorkAt",now)
          .putBoolean("lastWorkInside",inside).apply();
      try {
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime()+300000L,signal(c,"followup",id));
      } catch (RuntimeException unavailable) { /* The first notification can still be delivered. */ }
    }
    nm.notify(WORK,n.build());
  }

  static void homeSeen(Context c,String id) throws JSONException {
    SharedPreferences p=prefs(c);
    JSONObject home=new JSONObject(p.getString("sites","{}")).optJSONObject("home");
    if (home==null || !home.getString("id").equals(id)) return;
    String today=LocalDate.now(ZoneId.of(p.getString("timezone","Asia/Kolkata"))).toString();
    p.edit().putString("homeDay",today).remove("homePending").apply();
    c.getSystemService(NotificationManager.class).cancel(HOME);
  }

  private static void prompt(Context c,boolean home,boolean inside,boolean passive) {
    SharedPreferences p=prefs(c);
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    try {
      String kind=home?"home":"work";
      JSONObject site=new JSONObject(p.getString("sites","{}")).optJSONObject(kind);
      if (site==null) return;
      log(c,site.getString("id"),kind,inside);
      if (!home) {
        if (inside==p.getBoolean("working",false) ||
            (inside && LocalDate.now(ZoneId.of("Asia/Kolkata")).toString().equals(p.getString("completed","")))) {
          p.edit().remove("lastWorkAt").apply();
          cancelWork(c);
          return;
        }
        long last=p.getLong("lastWorkAt",0);
        boolean same=p.getBoolean("lastWorkInside",false)==inside;
        if ((passive && same && last>0 && System.currentTimeMillis()-last<86400000L) ||
            PlaceReading.repeat(inside,p.getBoolean("lastWorkInside",false),last,System.currentTimeMillis())) return;
        showWork(c,new JSONObject().put("id",UUID.randomUUID().toString()).put("site",site.getString("id"))
            .put("at",System.currentTimeMillis()).put("inside",inside),false);
        return;
      }
      if (!inside) {
        nm.cancel(HOME);
        p.edit().remove("homePending").apply();
        return;
      }
      if (foreground) return;
      LocalDate today=LocalDate.now(ZoneId.of(p.getString("timezone","Asia/Kolkata")));
      if (today.toString().equals(p.getString("homeDay",""))) return;
      JSONArray dates=new JSONArray(p.getString("dates","[]"));
      boolean due=false;
      for(int j=0;j<dates.length();j++) if(today.minusDays(1).toString().equals(dates.optString(j))) due=true;
      if (!due) return;
      AlertSounds.channels(nm);
      if (nm.getNotificationChannel(Timers.HOME).getImportance()==NotificationManager.IMPORTANCE_NONE) return;
      String nonce=UUID.randomUUID().toString();
      Intent review=new Intent(c,MainActivity.class).setAction(Timers.ACTION+"open")
          .putExtra("route","/planning/daily").putExtra("homeId",nonce);
      Notification.Builder n=new Notification.Builder(c,Timers.HOME).setSmallIcon(R.drawable.timer)
          .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
          .setContentTitle("Welcome home").setContentText("Review yesterday’s unfinished tasks.")
          .setTimeoutAfter(900000L).setContentIntent(PendingIntent.getActivity(c,74,review,
              PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
      nm.notify(HOME,n.build());
      p.edit().putString("homePending",nonce).putLong("homeAt",System.currentTimeMillis())
          .putString("homeDay",today.toString()).apply();
    } catch(RuntimeException | JSONException e) {
      android.util.Log.w("LifeOS","Unable to show saved place prompt");
    }
  }
}
