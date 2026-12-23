package life.os.mobile;

import android.app.*;
import android.content.*;
import android.provider.Settings;
import android.Manifest;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
public class ServiceHealthTest {
  final Application app=RuntimeEnvironment.getApplication();
  SharedPreferences state;
  @Before public void setup() throws Exception {
    state=app.getSharedPreferences("protection_health",0);
    state.edit().clear().apply();
    Protection.save(app,new JSONObject().put("reels",true).put("banner",true));
    shadowOf(app).grantPermissions(Manifest.permission.FOREGROUND_SERVICE,
        Manifest.permission.FOREGROUND_SERVICE_SPECIAL_USE,Manifest.permission.POST_NOTIFICATIONS);
    Settings.Secure.putString(app.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        new ComponentName(app,FeedBlocker.class).flattenToString());
  }
  @Test public void exactComponentAndOemNames() {
    ComponentName c=new ComponentName("life.os.mobile.preview","life.os.mobile.FeedBlocker");
    assertTrue(PermissionManager.contains("other/.Access:"+c.flattenToString(),c));
    assertFalse(PermissionManager.contains(c.flattenToString()+"Beta",c));
    assertFalse(PermissionManager.contains(null,c));
    assertEquals("vivo",OEMCompatibilityManager.family("BBK","iQOO"));
    assertEquals("vivo",OEMCompatibilityManager.family("vivo","vivo"));
    assertEquals("oppo",OEMCompatibilityManager.family("realme","x"));
    assertEquals("oneplus",OEMCompatibilityManager.family("OPPO","OnePlus"));
    assertEquals("xiaomi",OEMCompatibilityManager.family("Xiaomi","POCO"));
    assertEquals("samsung",OEMCompatibilityManager.family("SAMSUNG","samsung"));
  }
  @Test public void boundedDiagnosticsAndCooldown() throws Exception {
    for (int i=0;i<20;i++) ServiceHealthManager.event(app,"Test "+i);
    JSONArray events=ServiceHealthManager.status(app).getJSONArray("events");
    assertEquals(12,events.length());
    assertEquals("Test 8",events.getJSONObject(0).getString("label"));
    assertEquals(60000,ServiceHealthManager.delay(1));
    assertEquals(120000,ServiceHealthManager.delay(2));
    assertEquals(3600000,ServiceHealthManager.delay(99));
    ServiceHealthManager.recordExit(app,200,ApplicationExitInfo.REASON_LOW_MEMORY);
    ServiceHealthManager.recordExit(app,300,ApplicationExitInfo.REASON_PACKAGE_UPDATED);
    assertEquals(200,ServiceHealthManager.status(app).getLong("unexpected"));
    assertEquals("App updated",ServiceHealthManager.status(app).getString("exitReason"));
    ServiceHealthManager.recordExit(app,100,ApplicationExitInfo.REASON_CRASH);
    assertEquals(300,ServiceHealthManager.status(app).getLong("exitAt"));
  }
  @Test public void distinguishesUnavailableSettingsRevocationAndExit() throws Exception {
    state.edit().putBoolean("monitor",true).apply();
    assertEquals("Granted",ServiceHealthManager.status(app).getString("accessState"));
    ServiceHealthManager.recordExit(app,100,ApplicationExitInfo.REASON_CRASH);
    assertTrue(ServiceHealthManager.status(app).getString("diagnosis").contains("crash"));
    ServiceHealthManager.recordExit(app,200,ApplicationExitInfo.REASON_ANR);
    assertTrue(ServiceHealthManager.status(app).getString("diagnosis").contains("responding"));
    Settings.Secure.putString(app.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,null);
    ServiceHealthManager.check(app,true);
    JSONObject status=ServiceHealthManager.status(app);
    assertEquals("Unverified",status.getString("accessState"));
    assertTrue(status.getBoolean("unavailable"));
    assertTrue(ServiceHealthManager.wanted(app));
    assertNull(shadowOf(app).getNextStartedService());
    Settings.Secure.putString(app.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,"");
    ServiceHealthManager.check(app,true);
    assertEquals("Revoked",ServiceHealthManager.status(app).getString("accessState"));
    assertFalse(ServiceHealthManager.wanted(app));
  }
  @Test public void bootAndUpdatesDoNotOptIn() {
    BootCompletedReceiver receiver=new BootCompletedReceiver();
    receiver.onReceive(app,new Intent(Intent.ACTION_BOOT_COMPLETED));
    receiver.onReceive(app,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
    assertNull(shadowOf(app).getNextStartedService());
    assertFalse(ServiceHealthManager.wanted(app));
  }
  @Test public void disconnectDoesNotPostponePermissionCheck() throws Exception {
    OverlayService service=Robolectric.buildService(OverlayService.class).create().get();
    try {
      state.edit().putBoolean("monitor",true).apply();
      assertEquals(Service.START_STICKY,service.onStartCommand(null,0,1));
      // No UI status read. A sticky monitor start must record the initial grant.
      String key=Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES;
      Settings.Secure.putString(app.getContentResolver(),key,"");
      app.getContentResolver().notifyChange(Settings.Secure.getUriFor(key),null);
      shadowOf(android.os.Looper.getMainLooper()).idle();
      OverlayService.changed();
      shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));
      assertFalse(ServiceHealthManager.wanted(app));
      assertTrue(state.getLong("accessOffAt",0)>0);
      assertEquals("",Settings.Secure.getString(app.getContentResolver(),key));
    } finally {service.onDestroy();}
  }
  @Test public void stickyRecreationAndTaskRemovalRespectAccess() {
    OverlayService service=Robolectric.buildService(OverlayService.class).create().get();
    try {
      assertEquals(Service.START_NOT_STICKY,service.onStartCommand(null,0,1));
      state.edit().putBoolean("monitor",true).apply();
      assertTrue(PermissionManager.access(app));
      assertTrue(ServiceHealthManager.eligible(app));
      assertEquals(Service.START_STICKY,service.onStartCommand(null,0,2));
      assertTrue(OverlayService.running());
      assertNotNull(shadowOf(service).getLastForegroundNotification());
      service.onTaskRemoved(null);
      assertTrue(OverlayService.running());
      assertNull(shadowOf(app).getNextStartedService());
      Settings.Secure.putString(app.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,"");
      assertEquals(Service.START_NOT_STICKY,service.onStartCommand(null,0,3));
      assertFalse(ServiceHealthManager.eligible(app));
    } finally {service.onDestroy();}
    assertFalse(OverlayService.running());
  }
}
