package life.os.mobile;

import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.LocalTime;
import java.util.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE,qualifiers="w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ProtectionTest {
  private final Application app = RuntimeEnvironment.getApplication();
  @Before public void reset() throws Exception {
    Protection.prefs(app).edit().clear().apply();
    Protection.save(app,new JSONObject().put("banner",true).put("reels",true).put("temporary",true));
  }
  @Test public void scheduleBoundariesAndMidnight() {
    LocalTime start=LocalTime.of(22,0),end=LocalTime.of(7,0);
    assertTrue(Protection.scheduled(start,start,end));
    assertTrue(Protection.scheduled(LocalTime.MIDNIGHT,start,end));
    assertFalse(Protection.scheduled(end,start,end));
    assertFalse(Protection.scheduled(LocalTime.NOON,start,end));
    assertTrue(Protection.scheduled(LocalTime.NOON,end,start));
  }
  @Test public void exceptionsExpireAndStayScoped() throws Exception {
    Protection.Hit hit=Protection.app("reels");
    assertTrue(Protection.grant(app,hit));
    assertTrue(Protection.allowed(hit));
    assertFalse(Protection.allowed(Protection.app("shorts")));
    assertFalse(Protection.grant(app,hit));
    org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(6));
    assertFalse(Protection.allowed(hit));
    assertFalse(Protection.grant(app,hit));
    assertTrue(Protection.cooldown(app)>0);
    assertFalse(new Protection.Hit("web","a.example","one").same(new Protection.Hit("web","b.example","one")));
  }
  @Test public void checkPolicyAndPrivateState() throws Exception {
    assertFalse(Protection.enabled(app,"snap"));
    Protection.save(app,new JSONObject().put("banner",true).put("mode","focus").put("stories",true));
    assertFalse(Protection.active(app));
    JSONObject timer=new JSONObject().put("mode","pomodoro").put("phase","focus").put("status","running")
        .put("startedAtMs",System.currentTimeMillis()).put("targetDurationMs",600000);
    Timers.prefs(app).edit().putString("state",timer.toString()).apply();
    assertTrue(Protection.active(app));
    Timers.prefs(app).edit().putString("state",timer.put("phase","break").toString()).apply();
    assertFalse(Protection.active(app));
    Protection.count(app,"stories");
    assertEquals(1,Protection.total(app));
    assertFalse(Protection.status(app).has("host"));
    assertThrows(IllegalArgumentException.class,()->Protection.save(app,new JSONObject().put("allow","https://bad.test/path")));
    assertTrue(Protection.enabled(app,"stories"));
  }
  @Test public void protectedReaderRejectsBeforeNavigation() throws Exception {
    Protection.save(app,new JSONObject().put("web",true).put("adult",false).put("banner",false)
        .put("temporary",true).put("minutes",1).put("deny","example.org").put("allow","health.example.org"));
    ProtectedBrowser reader=Robolectric.buildActivity(ProtectedBrowser.class).setup().get();
    EditText input=org.robolectric.util.ReflectionHelpers.getField(reader,"input");
    android.webkit.WebView page=org.robolectric.util.ReflectionHelpers.getField(reader,"page");
    input.setText("https://sub.example.org/private");
    input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
    assertEquals(1,Protection.today(reader,"web"));
    assertNull(page.getUrl());
    assertEquals("",input.getText().toString());
    assertFalse(Protection.status(reader).toString().contains("private"));
    reader.onBackPressed();
    input.setText("health.example.org");
    input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
    assertEquals("https://health.example.org",page.getUrl());
    assertEquals(1,Protection.today(reader,"web"));
    Protection.Hit hit=Protection.site(reader,DomainRules.address("sub.example.org"));
    assertTrue(Protection.grant(reader,hit));
    input.setText("sub.example.org");
    input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
    assertEquals("https://sub.example.org",page.getUrl());
    page.getWebViewClient().onPageStarted(page,page.getUrl(),null);
    assertEquals(View.VISIBLE,page.getVisibility());
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(61));
    assertEquals(View.INVISIBLE,page.getVisibility());
    assertEquals(2,Protection.today(reader,"web"));
    reader.finish();
  }

  @Test public void blockedSearchNeverReachesReaderWebView() throws Exception {
    Protection.save(app,new JSONObject().put("web",true).put("adult",false).put("banner",true)
        .put("keywords","free games\nreels"));
    ProtectedBrowser reader=Robolectric.buildActivity(ProtectedBrowser.class).setup().get();
    EditText input=org.robolectric.util.ReflectionHelpers.getField(reader,"input");
    android.webkit.WebView page=org.robolectric.util.ReflectionHelpers.getField(reader,"page");
    for(String blocked:new String[]{"FREE games today","https://example.org/reels","https://duckduckgo.com/?q=free%20Games"}) {
      input.setText(blocked);
      input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
      assertNull(page.getUrl());
      assertEquals("",input.getText().toString());
      assertNotNull(org.robolectric.util.ReflectionHelpers.getField(reader,"block"));
      reader.onBackPressed();
    }
    assertEquals(3,Protection.today(reader,"web"));
    assertFalse(Protection.status(reader).toString().contains("today"));
    input.setText("online study");
    input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
    assertTrue(page.getUrl().contains("online%20study"));
    reader.finish();
  }

  @Test public void keywordEditsAreAtomicAndOlderConfigPreservesThem() throws Exception {
    JSONObject next=new JSONObject().put("web",true).put("banner",false).put("adult",false);
    Protection.save(app,next.put("keywords","reel").put("partialKeywords",true));
    next.remove("keywords");
    next.remove("partialKeywords");
    Protection.save(app,next.put("safe",true));
    assertTrue(Protection.status(app).getBoolean("partialKeywords"));
    assertEquals("reel",Protection.status(app).getString("keywords"));
    assertThrows(IllegalArgumentException.class,()->Protection.save(app,next.put("keywords","free games\nFree-Games").put("web",false)));
    assertTrue(Protection.enabled(app,"web"));
    assertEquals("reel",Protection.status(app).getString("keywords"));
    Protection.save(app,next.put("keywords",""));
    assertEquals("",Protection.status(app).getString("keywords"));
  }

  @Test public void previewAndRender() throws Exception {
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();
    ProtectionPanel.preview(a);
    Dialog dialog=org.robolectric.shadows.ShadowDialog.getLatestDialog();
    assertTrue(dialog.isShowing());
    dialog.dismiss();
    for(int i=0;i<8;i++) Protection.count(app,"reels");
    for(int width:new int[]{320,360,390,768}) {
      if (width==390) {
        JSONObject timer=new JSONObject().put("mode","pomodoro").put("phase","focus").put("status","running")
            .put("startedAtMs",System.currentTimeMillis()).put("targetDurationMs",881000);
        Timers.prefs(app).edit().putString("state",timer.toString()).apply();
      }
      boolean iron=width==390;
      boolean light=width==768 || width==360;
      ProtectionPanel.appearance(a,new JSONObject().put("iron",iron).put("theme",light?"light":"dark").put("reduce",true));
      ProtectionPanel panel=new ProtectionPanel(a,width==360?new Protection.Hit("web","example.org","On your blocklist"):Protection.app(iron?"spotlight":"reels"),false,()->{});
      assertEquals(iron,panel.iron);
      assertEquals(light,panel.light);
      int w=width*2,h=width==320?1160:1688;
      panel.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
      panel.layout(0,0,w,h);
      assertTrue(panel.card.getWidth()<=w);
      assertTrue(panel.card.getChildCount()>=8);
      assertFalse(panel.animate);
      for(int i=0;i<panel.card.getChildCount();i++) assertTrue(panel.card.getChildAt(i).getRight()<=w);
      String dir=System.getProperty("lifeos.shots");
      if(dir!=null) {
        Bitmap bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bmp);
        canvas.drawColor(light?0xffbbbfe1:0xff2a2649);
        panel.draw(canvas);
        try(FileOutputStream output=new FileOutputStream(dir+"/panel"+width+".png")) {
          bmp.compress(Bitmap.CompressFormat.PNG,100,output);
        }
      }
    }
    a.finish();
  }
}
