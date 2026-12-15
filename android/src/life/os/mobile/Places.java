package life.os.mobile;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.LocationManager;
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
  private static final String CHANNEL = "place_questions_v1";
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
  static boolean enabled(Context c) {
    return prefs(c).getBoolean("enabled",false) && precise(c) && background(c)
        && c.getSystemService(NotificationManager.class).areNotificationsEnabled();
  }

  static String toggle(Activity c, boolean enable) {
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
    return enabled(c) ? "on" : enable ? "unavailable" : "off";
  }

  static void configure(Context c, JSONObject snapshot) throws JSONException {
    SharedPreferences p=prefs(c);
    String before=p.getString("sites","{}");
    JSONObject sites=new JSONObject();
    for(String name:new String[]{"work","home"}) {
      JSONObject place=snapshot.optJSONObject(name);
      if (place!=null) sites.put(name,place);
    }
    String after=sites.toString();
    p.edit().putString("sites",after).putString("dates",snapshot.getJSONArray("dates").toString())
      .putString("timezone",snapshot.getString("timezone")).putBoolean("working",snapshot.getBoolean("working")).apply();
    if (!before.equals(after)) register(c);
  }

  private static PendingIntent fence(Context c,String name) {
    // LocationManager fills in KEY_PROXIMITY_ENTERING on this explicit broadcast.
    return PendingIntent.getBroadcast(c,0,new Intent(c,Places.class).setAction(ACTION+name),
      PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT>=31 ? PendingIntent.FLAG_MUTABLE : 0));
  }

  static void register(Context c) {
    LocationManager lm=c.getSystemService(LocationManager.class);
    SharedPreferences p=prefs(c);
    p.edit().remove("pending").remove("homePending").apply();
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    nm.cancel(WORK);
    nm.cancel(HOME);
    for (String name:new String[]{"work","home"}) {
      PendingIntent pi=fence(c,name);
      try {
        lm.removeProximityAlert(pi);
        JSONObject site=new JSONObject(p.getString("sites","{}")).optJSONObject(name);
        if (!enabled(c) || site==null) continue;
        lm.addProximityAlert(site.getDouble("latitude"),site.getDouble("longitude"),150f,-1,pi);
      } catch (RuntimeException | JSONException e) {
        p.edit().putBoolean("enabled",false).apply();
        pi.cancel();
      }
    }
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
    if (!enabled(c) || !i.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING)) return;
    boolean home=(ACTION+"home").equals(action);
    if (!home && !(ACTION+"work").equals(action)) return;
    boolean inside=i.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING,false);
    SharedPreferences p=prefs(c);
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    try {
      JSONObject site=new JSONObject(p.getString("sites","{}")).optJSONObject(home?"home":"work");
      if (site==null) return;
      nm.cancel(home?HOME:WORK);
      p.edit().remove(home ? "homePending" : "pending").apply();
      if (foreground) return;
      if (home) {
        if (!inside) return;
        LocalDate today=LocalDate.now(ZoneId.of(p.getString("timezone","Asia/Kolkata")));
        if (today.toString().equals(p.getString("homeDay",""))) return;
        JSONArray dates=new JSONArray(p.getString("dates","[]"));
        boolean due=false;
        for (int j=0;j<dates.length();j++) if(today.minusDays(1).toString().equals(dates.optString(j))) due=true;
        if (!due) return;
        p.edit().putString("homeDay",today.toString()).apply();
      } else if (inside==p.getBoolean("working",false)) return;
      NotificationChannel channel=new NotificationChannel(CHANNEL,"Work and home prompts",NotificationManager.IMPORTANCE_DEFAULT);
      channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
      nm.createNotificationChannel(channel);
      Notification.Builder n=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.timer)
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
    } catch(RuntimeException | JSONException e) {
      android.util.Log.w("LifeOS","Unable to show saved place prompt");
    }
  }
}
