package life.os.mobile;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;

/** User-visible companion. Only Android can bind FeedBlocker and supply the overlay token. */
public final class OverlayService extends Service {
  static final String CHANNEL="protection_health_v1";
  private static final int ONGOING=9101, ALERT=9102;
  private static final String STOP="life.os.mobile.STOP_MONITOR";
  private static OverlayService instance;
  private final Handler main=new Handler(Looper.getMainLooper());
  private final Runnable verify=()->ServiceHealthManager.check(this,false);
  // A later disconnect must not cancel the faster settings observer.
  private final Runnable verifyPermission=()->ServiceHealthManager.check(this,false);

  private boolean observing;
  private final android.database.ContentObserver permissionChange=new android.database.ContentObserver(main) {
    @Override public void onChange(boolean selfChange) {
      main.removeCallbacks(verifyPermission);
      main.postDelayed(verifyPermission,2000);
    }
  };
  static boolean running() { return instance!=null; }
  static void changed() {
    if (instance==null) return;
    instance.main.removeCallbacks(instance.verify);
    if (!FeedBlocker.connected()) instance.main.postDelayed(instance.verify,20000);
  }
  static void clearAlert(Context c) { c.getSystemService(NotificationManager.class).cancel(ALERT); }
  private static Notification.Builder notification(Context c,String title,String detail) {
    NotificationManager nm=c.getSystemService(NotificationManager.class);
    NotificationChannel channel=new NotificationChannel(CHANNEL,"Protection status",NotificationManager.IMPORTANCE_LOW);
    channel.setShowBadge(false);
    nm.createNotificationChannel(channel);
    Intent dashboard=new Intent(c,MainActivity.class).setAction(Timers.ACTION+"open")
        .putExtra("route","/growth/feeds").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
    return new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.protection)
        .setContentTitle(title).setContentText(detail).setStyle(new Notification.BigTextStyle().bigText(detail))
        .setContentIntent(PendingIntent.getActivity(c,ONGOING,dashboard,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT))
        .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true);
  }
  static void alert(Context c,String reason) {
    if (!PermissionManager.notifications(c)) return;
    try {
      c.getSystemService(NotificationManager.class).notify(ALERT,notification(c,"Review Life OS protection",reason)
          .setAutoCancel(true).build());
    } catch(RuntimeException unavailable) { ServiceHealthManager.event(c,"Recovery notification unavailable"); }
  }

  @Override public int onStartCommand(Intent intent,int flags,int startId) {
    if (intent!=null && STOP.equals(intent.getAction())) {
      ServiceHealthManager.disable(this);
      stopSelf();
      return START_NOT_STICKY;
    }
    ServiceHealthManager.readExit(this);
    if (!ServiceHealthManager.eligible(this)) {
      stopSelf();
      return START_NOT_STICKY;
    }
    try {
      PendingIntent stop=PendingIntent.getService(this,ONGOING,new Intent(this,OverlayService.class)
          .setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
      Notification note=notification(this,"Life OS · Background monitor",
          "Watching the Accessibility connection. Tap to review protection.")
          .setOngoing(true).setCategory(Notification.CATEGORY_SERVICE)
          .addAction(new Notification.Action.Builder(null,"Stop monitor",stop).build()).build();
      if (Build.VERSION.SDK_INT>=34) startForeground(ONGOING,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
      else startForeground(ONGOING,note);
    } catch (RuntimeException denied) {
      ServiceHealthManager.denied(this);
      stopSelf();
      return START_NOT_STICKY;
    }
    boolean first=instance!=this;
    instance=this;
    if(first) {
      ServiceHealthManager.event(this,intent==null?"Monitor restored":"Monitor started");
      try {
        getContentResolver().registerContentObserver(android.provider.Settings.Secure.getUriFor(
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),false,permissionChange);
        observing=true;
      } catch(RuntimeException unsupported) {ServiceHealthManager.event(this,"Permission observer unavailable");}
    }
    ServiceHealthManager.started(this);
    changed();
    return START_STICKY;
  }
  @Override public void onTaskRemoved(Intent root) {
    ServiceHealthManager.event(this,"Removed from Recents");
    super.onTaskRemoved(root);
  }
  @Override public void onDestroy() {
    if(observing) {
      try {getContentResolver().unregisterContentObserver(permissionChange);}
      catch(RuntimeException ignored) {}
      observing=false;
    }
    main.removeCallbacksAndMessages(null);
    if(instance==this) {
      instance=null;
      ServiceHealthManager.stopped(this);
    }
    super.onDestroy();
  }
  @Override public IBinder onBind(Intent i) { return null; }
}
