package life.os.mobile;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.location.LocationManager;
import java.time.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
public class PlacesTest {
  Application app;
  NotificationManager manager;
  SharedPreferences prefs;
  Places receiver;
  @Before public void setup() throws Exception {
    app=RuntimeEnvironment.getApplication();
    shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
      Manifest.permission.ACCESS_BACKGROUND_LOCATION,Manifest.permission.POST_NOTIFICATIONS);
    shadowOf(app.getSystemService(LocationManager.class)).setLocationEnabled(true);
    manager=app.getSystemService(NotificationManager.class);
    prefs=Places.prefs(app);
    prefs.edit().clear().putBoolean("enabled",true)
      .putString("sites","{\"work\":{\"id\":\"office\"},\"home\":{\"id\":\"house\"}}").apply();
    receiver=new Places();
    Places.foreground=false;
    assertTrue(Places.enabled(app));
  }
  void visit(String kind,boolean inside) {
    receiver.onReceive(app,new Intent(Places.ACTION+kind).putExtra(LocationManager.KEY_PROXIMITY_ENTERING,inside));
  }
  @Test public void checkInThenOut() throws Exception {
    visit("work",true);
    Notification n=shadowOf(manager).getNotification(72);
    assertNotNull(n);
    assertEquals("Yes, check in",n.actions[0].title);
    Intent yes=shadowOf(n.actions[0].actionIntent).getSavedIntent();
    assertEquals("",Places.consume(app,yes,"wrong-site"));
    JSONObject pending=new JSONObject(prefs.getString("pending","{}"));
    Places.foreground=true;
    String shared=Places.foregroundAlert(app,new JSONObject(pending.toString()).put("id","replacement"));
    assertEquals(pending.getString("id"),new JSONObject(shared).getString("id"));
    assertTrue(new JSONObject(Places.consume(app,yes,"office")).getBoolean("yes"));
    assertEquals("",Places.consume(app,yes,"office"));
    Places.workState(app,new JSONObject().put("working",true).put("completed",""));
    visit("work",false);
    n=shadowOf(manager).getNotification(72);
    assertEquals("Yes, check out",n.actions[0].title);
    receiver.onReceive(app,shadowOf(n.actions[1].actionIntent).getSavedIntent());
    assertNull(shadowOf(manager).getNotification(72));
    assertTrue(prefs.getBoolean("working",false));
    assertEquals(2,new JSONArray(prefs.getString("history","[]")).length());
  }
  @Test public void homeTasksOnceAndNoSecondWorkday() throws Exception {
    LocalDate today=LocalDate.now(ZoneId.of("Asia/Kolkata"));
    Places.workState(app,new JSONObject().put("working",false).put("completed",today.toString()));
    visit("work",true);
    assertNull(shadowOf(manager).getNotification(72));
    prefs.edit().putString("dates",new JSONArray().put(today.minusDays(1).toString()).toString()).apply();
    visit("home",true);
    assertNotNull(shadowOf(manager).getNotification(73));
    visit("home",false);
    visit("home",true);
    assertNull(shadowOf(manager).getNotification(73));
  }
}
