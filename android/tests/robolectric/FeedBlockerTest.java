package life.os.mobile;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.os.PowerManager;
import android.provider.Settings;
import android.graphics.Rect;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.time.Duration;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static life.os.mobile.FeedRules.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, manifest=Config.NONE, shadows=FeedBlockerTest.Window.class)
public class FeedBlockerTest {
  @Implements(AccessibilityService.class)
  public static class Window extends org.robolectric.shadows.ShadowService {
    static AccessibilityNodeInfo first, second;
    static int calls, expected;
    static AccessibilityServiceInfo info;
    @Implementation protected AccessibilityServiceInfo getServiceInfo() {return info;}
    @Implementation protected void setServiceInfo(AccessibilityServiceInfo next) {info=next;}
    @Implementation protected AccessibilityNodeInfo getRootInActiveWindow() {
      AccessibilityNodeInfo result = first;
      first = second;
      return result;
    }
    @Implementation protected boolean performGlobalAction(int action) {
      assertEquals(expected,action);
      calls++;
      return true;
    }
  }

  FeedBlocker service;
  @Before public void start() {
    Window.calls = 0;
    Window.expected=AccessibilityService.GLOBAL_ACTION_BACK;
    Window.info=new AccessibilityServiceInfo();
    service = Robolectric.buildService(FeedBlocker.class).create().get();
    FeedBlocker.prefs(service).edit().clear().apply();
    Settings.Secure.putString(service.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        new ComponentName(service,FeedBlocker.class).flattenToString());
    service.onServiceConnected();
  }
  @After public void end() { service.onDestroy(); }

  AccessibilityNodeInfo node(String pkg, String id, int height) {
    AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain();
    node.setPackageName(pkg);
    node.setViewIdResourceName(pkg + ":id/" + id);
    node.setVisibleToUser(true);
    node.setBoundsInScreen(new Rect(0, 0, 1000, height));
    return node;
  }

  AccessibilityNodeInfo viewer(String pkg, String id) {
    AccessibilityNodeInfo root = node(pkg, "root", 1800);
    shadowOf(root).addChild(node(pkg, id, 1700));
    return root;
  }

  @Test public void distinguishesViewerFromPreviewsAndMessages() {
    assertTrue(FeedBlocker.isViewer(viewer(INSTAGRAM,"clips_viewer_view_pager"), INSTAGRAM));
    assertTrue(FeedBlocker.isViewer(viewer(YOUTUBE,"reel_watch_fragment_root"), YOUTUBE));
    assertFalse(FeedBlocker.isViewer(viewer(YOUTUBE,"watch_player"), YOUTUBE));
    AccessibilityNodeInfo inbox = node(INSTAGRAM, "direct_thread", 1800);
    shadowOf(inbox).addChild(node(INSTAGRAM, "clips_viewer_container", 380));
    shadowOf(inbox).addChild(node(INSTAGRAM, "clips_tab", 75));
    assertFalse(FeedBlocker.isViewer(inbox, INSTAGRAM));
    assertFalse(FeedBlocker.isViewer(viewer(INSTAGRAM,"clips_video_container"), INSTAGRAM));
    assertFalse(FeedBlocker.isViewer(viewer(YOUTUBE,"clips_viewer_container"), YOUTUBE));
    assertFalse(FeedBlocker.isViewer(viewer("unrelated","clips_viewer_container"), INSTAGRAM));
  }

  @Test public void requiresVisibleControlsAndSelection() {
    AccessibilityNodeInfo tab = node(INSTAGRAM,"clips_tab",100);
    assertFalse(FeedBlocker.isViewer(tab, INSTAGRAM));
    tab.setSelected(true);
    assertTrue(FeedBlocker.isViewer(tab, INSTAGRAM));
    tab.setVisibleToUser(false);
    assertFalse(FeedBlocker.isViewer(tab, INSTAGRAM));
  }

  private void configure(boolean reels, boolean shorts) throws Exception {
    FeedBlocker.configure(service, new JSONObject().put("reels", reels)
        .put("shorts", shorts).put("banner", false));
  }

  private void show(String pkg, String after) {
    String id = pkg.equals(INSTAGRAM) ? "clips_viewer_view_pager" : "reel_watch_fragment_root";
    Window.first = viewer(pkg,id);
    Window.second = viewer(after,id);
    AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
    event.setPackageName(pkg);
    ReflectionHelpers.setField(event, "mSourceWindowId", Window.first.getWindowId());
    service.onAccessibilityEvent(event);
    service.onAccessibilityEvent(event);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
  }

  @Test public void offByDefaultAndNoBackAfterAppSwitch() throws Exception {
    show(INSTAGRAM,INSTAGRAM);
    configure(true,false);
    show(YOUTUBE,YOUTUBE);
    show(INSTAGRAM,"other.app");
    assertEquals(0,Window.calls);
    show(INSTAGRAM,INSTAGRAM);
    assertEquals(1,Window.calls);
    show(INSTAGRAM,INSTAGRAM);
    assertEquals(1,Window.calls);
    assertEquals(1,new JSONObject(FeedBlocker.status(service)).getInt("reelsCount"));
  }

  @Test public void shortsIndependentAndCountsResetAtMidnight() throws Exception {
    configure(false,true);
    show(INSTAGRAM,INSTAGRAM);
    show(YOUTUBE,YOUTUBE);
    assertEquals(1,Window.calls);
    assertEquals(1,new JSONObject(FeedBlocker.status(service)).getInt("shortsCount"));
    FeedBlocker.prefs(service).edit().putString("day","2000-01-01").apply();
    assertEquals(0,new JSONObject(FeedBlocker.status(service)).getInt("shortsCount"));
    FeedBlocker.count(service,"reels");
    assertEquals(0,new JSONObject(FeedBlocker.status(service)).getInt("shortsCount"));
  }

  @Test public void snapchatIgnoresCameraChatsAndUnrecognisedLayouts() {
    String pkg=Protection.SNAP;
    assertEquals("spotlight",ScreenDetector.snap(viewer(pkg,"spotlight_viewer")));
    assertEquals("stories",ScreenDetector.snap(viewer(pkg,"story_viewer_root")));
    assertEquals("discover",ScreenDetector.snap(viewer(pkg,"discover_feed")));
    assertEquals("essential",ScreenDetector.snap(viewer(pkg,"camera_root")));
    assertEquals("essential",ScreenDetector.snap(viewer(pkg,"chat_container")));
    assertEquals("unknown",ScreenDetector.snap(viewer(pkg,"changed_controls")));
    AccessibilityNodeInfo root=viewer(pkg,"camera_root");
    AccessibilityNodeInfo tab=node(pkg,"spotlight_tab",90);
    tab.setSelected(true);
    shadowOf(root).addChild(tab);
    assertEquals("unknown",ScreenDetector.snap(root));
    assertNull(ScreenDetector.snapSignal("stories_tab",false,true));
    assertNull(ScreenDetector.snapSignal("story_viewer",false,false));
  }

  @Test public void readsOnlyCommittedVisibleToolbarForExpectedPackage() {
    String pkg="com.android.chrome", id=pkg+":id/url_bar";
    AccessibilityNodeInfo bar=node(pkg,"url_bar",120);
    bar.setText("https://example.org/path?q=private");
    assertEquals("example.org",ScreenDetector.toolbar(bar,pkg,id).host);
    assertNull(ScreenDetector.toolbar(bar,"com.brave.browser",id));
    assertNull(ScreenDetector.toolbar(bar,pkg,pkg+":id/web_content"));
    bar.setFocused(true);
    assertNull(ScreenDetector.toolbar(bar,pkg,id));
    bar.setFocused(false);
    bar.setPassword(true);
    assertNull(ScreenDetector.toolbar(bar,pkg,id));
    bar.setPassword(false);
    bar.setVisibleToUser(false);
    assertNull(ScreenDetector.toolbar(bar,pkg,id));
  }

  @Test public void probeRetainsLabelWithoutReplayingActions() throws Exception {
    FeedBlocker.configure(service,new JSONObject().put("banner",false).put("spotlight",true));
    FeedBlocker.probe(service);
    String pkg=Protection.SNAP;
    for(String section:new String[]{"spotlight_viewer","camera_root","unknown"}) {
      Window.first=viewer(pkg,section);
      Window.second=viewer(pkg,section);
      AccessibilityEvent e=AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
      e.setPackageName(pkg);
      ReflectionHelpers.setField(e,"mSourceWindowId",Window.first.getWindowId());
      service.onAccessibilityEvent(e);
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
      assertEquals(1,Window.calls);
      assertEquals("spotlight",new JSONObject(FeedBlocker.status(service)).getString("snapResult"));
    }
  }

  @Test public void selectedLeafRequiresExplicitTabSemantics() {
    AccessibilityNodeInfo root=node(Protection.SNAP,"root",1800);
    AccessibilityNodeInfo leaf=node(Protection.SNAP,"a",80);
    leaf.setBoundsInScreen(new Rect(20,1630,165,1730));
    leaf.setViewIdResourceName(null);
    leaf.setClassName("android.view.View");
    leaf.setClickable(true);
    leaf.setSelected(true);
    leaf.setContentDescription("Spotlight");
    shadowOf(root).addChild(leaf);
    assertEquals("unknown",ScreenDetector.snap(root));
    leaf.setContentDescription("Spotlight, Tab 5 of 5");
    assertEquals("spotlight",ScreenDetector.snap(root));
    leaf.setSelected(false);
    assertEquals("unknown",ScreenDetector.snap(root));
  }

  @Test public void probeSurvivesLostPermissionAndRebindWithoutReplaying() throws Exception {
    configure(true,true);
    FeedBlocker.probe(service);
    send(tab("spotlight"),tab("spotlight"),Protection.SNAP,1000);
    Settings.Secure.putString(service.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,"");
    service.onUnbind(new Intent());
    JSONObject report=new JSONObject(FeedBlocker.status(service));
    assertEquals("interrupted",report.getString("snapPhase"));
    assertEquals("spotlight",report.getString("snapResult"));
    long off=report.getJSONObject("health").getLong("accessOffAt");
    assertTrue(off>0);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(65));
    assertEquals(off,ServiceHealthManager.status(service).getLong("accessOffAt"));
    assertFalse(new JSONObject(FeedBlocker.probe(service)).getBoolean("probe"));
    Settings.Secure.putString(service.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        new ComponentName(service,FeedBlocker.class).flattenToString());
    service.onServiceConnected();
    assertEquals("spotlight",new JSONObject(FeedBlocker.status(service)).getString("snapResult"));
    assertEquals(0,Window.calls);
    assertEquals("waiting",new JSONObject(FeedBlocker.probe(service)).getString("snapResult"));
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61));
    JSONObject finished=new JSONObject(FeedBlocker.status(service));
    assertEquals("complete",finished.getString("snapPhase"));
    assertFalse(finished.getBoolean("probe"));
    assertFalse(java.util.Arrays.asList(Window.info.packageNames).contains(Protection.SNAP));
  }

  @Test public void abandonedProbeIsInterruptedAfterProcessDeath() throws Exception {
    service.getSharedPreferences("snap_check",0).edit().putString("phase","running")
        .putString("result","unknown").apply();
    JSONObject report=new JSONObject(FeedBlocker.status(service));
    assertEquals("interrupted",report.getString("snapPhase"));
    assertFalse(report.getBoolean("probe"));
  }

  @Test public void separatesPermissionBindingAndReconnection() throws Exception {
    configure(true,false);
    Settings.Secure.putString(service.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        new ComponentName(service,FeedBlocker.class).flattenToString());
    assertTrue(new JSONObject(FeedBlocker.status(service)).getBoolean("connected"));
    assertArrayEquals(new String[]{INSTAGRAM},Window.info.packageNames);
    service.onUnbind(new Intent());
    JSONObject status=new JSONObject(FeedBlocker.status(service));
    assertTrue(status.getJSONObject("health").getBoolean("access"));
    assertFalse(status.getBoolean("connected"));
    show(INSTAGRAM,INSTAGRAM);
    assertEquals(0,Window.calls);
    service.onServiceConnected();
    show(INSTAGRAM,INSTAGRAM);
    assertEquals(1,Window.calls);
    Settings.Secure.putString(service.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,"");
    assertFalse(new JSONObject(FeedBlocker.status(service)).getBoolean("connected"));
  }

  @Test public void lockAndLongIdleDoNotDisableRules() throws Exception {
    configure(true,false);
    PowerManager pm=service.getSystemService(PowerManager.class);
    shadowOf(pm).setIsInteractive(false);
    show(INSTAGRAM,INSTAGRAM);
    assertEquals(0,Window.calls);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofHours(3));
    shadowOf(pm).setIsPowerSaveMode(true);
    shadowOf(pm).setIsInteractive(true);
    show(INSTAGRAM,INSTAGRAM);
    assertEquals(1,Window.calls);
    assertTrue(ServiceHealthManager.status(service).getBoolean("saver"));
  }
  private void send(AccessibilityNodeInfo first,AccessibilityNodeInfo second,String pkg,long millis) {
    Window.first=first;
    Window.second=second;
    AccessibilityEvent event=AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    event.setPackageName(pkg);
    if(first!=null) ReflectionHelpers.setField(event,"mSourceWindowId",first.getWindowId());
    service.onAccessibilityEvent(event);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
  }
  private AccessibilityNodeInfo tab(String label) {
    AccessibilityNodeInfo root=node(Protection.SNAP,"root",1800);
    AccessibilityNodeInfo control=node(Protection.SNAP,"a",94);
    control.setBoundsInScreen(new Rect(0,1620,160,1770));
    control.setCheckable(true);
    control.setChecked(true);
    AccessibilityNodeInfo icon=node(Protection.SNAP,"b",75);
    icon.setBoundsInScreen(new Rect(16,1640,94,1700));
    icon.setContentDescription(label+", Tab 4 of 5");
    shadowOf(control).addChild(icon);
    shadowOf(root).addChild(control);
    return root;
  }
  @Test public void snapchatIndependentCheckedNavigationAndFullApp() throws Exception {
    String pkg=Protection.SNAP;
    for(String section:new String[]{"spotlight","stories","discover"}) {
      FeedBlocker.configure(service,new JSONObject().put("banner",false).put(section,true));
      assertArrayEquals(new String[]{pkg},Window.info.packageNames);
      for(String screen:new String[]{"camera","chat","spotlight","stories","discover"}) {
        int before=Window.calls;
        assertEquals(section.equals(screen)?section:screen.equals("chat")||screen.equals("camera")?"essential":screen,ScreenDetector.snap(tab(screen)));
        send(tab(screen),tab(screen),pkg,1900);
        assertEquals(before+(section.equals(screen)?1:0),Window.calls);
      }
    }
    send(tab("discover"),tab("camera"),pkg,1900);
    assertEquals(3,Window.calls);
    FeedBlocker.configure(service,new JSONObject().put("banner",false).put("snap",true));
    Window.expected=AccessibilityService.GLOBAL_ACTION_HOME;
    send(tab("chat"),tab("chat"),pkg,1900);
    assertEquals(4,Window.calls);
  }
  @Test public void lateContentAndOnlyOneRetryWhenIdle() throws Exception {
    FeedBlocker.configure(service,new JSONObject().put("banner",false).put("stories",true));
    send(null,null,Protection.SNAP,100);
    Window.first=tab("stories");
    Window.second=tab("stories");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
    assertEquals(1,Window.calls);
    send(null,null,Protection.SNAP,2000);
    Window.first=tab("stories");
    Window.second=tab("stories");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofHours(1));
    assertEquals(1,Window.calls);
  }
  private AccessibilityNodeInfo browser(String pkg,String id,String host,boolean webView) {
    AccessibilityNodeInfo root=node(pkg,"root",1800);
    AccessibilityNodeInfo toolbar=node(pkg,"chrome",100);
    if(webView) toolbar.setClassName("android.webkit.WebView");
    AccessibilityNodeInfo bar=node(pkg,"url_bar",80);
    bar.setViewIdResourceName(id);
    bar.setText(host);
    shadowOf(toolbar).addChild(bar);
    shadowOf(root).addChild(toolbar);
    return root;
  }
  @Test public void browserRoutingPrivateAndEmbeddedFallbacks() throws Exception {
    FeedBlocker.configure(service,new JSONObject().put("web",true).put("banner",false).put("adult",false)
        .put("deny","example.org").put("allow","health.example.org"));
    for(String pkg:ScreenDetector.BROWSERS.keySet()){
      String id=pkg+":id/"+ScreenDetector.BROWSERS.get(pkg)[0];
      assertTrue(java.util.Arrays.asList(Window.info.packageNames).contains(pkg));
      int before=Window.calls;
      FeedBlocker.browserProbe(service);
      String blocked="https://news.example.org/page?q=private";
      assertNotNull(ScreenDetector.address(browser(pkg,id,blocked,false),pkg,new ScreenDetector.Observation(),false));
      send(browser(pkg,id,blocked,false),browser(pkg,id,blocked,false),pkg,1750);
      assertEquals(pkg,before+1,Window.calls);
      String status=FeedBlocker.status(service);
      assertFalse(status.contains("private"));
      assertFalse(status.contains("news.example.org"));
      assertTrue(status.contains("Back requested"));
      send(browser(pkg,id,blocked,false),browser(pkg,id,"health.example.org",false),pkg,1750);
      send(browser(pkg,id,"health.example.org",false),browser(pkg,id,"health.example.org",false),pkg,1750);
      send(browser(pkg,id,null,false),browser(pkg,id,null,false),pkg,1750);
      send(browser(pkg,id,blocked,true),browser(pkg,id,blocked,true),pkg,1750);
      assertEquals(before+1,Window.calls);
    }
    String pkg="org.mozilla.firefox",id="org.mozilla.components.browser.toolbar:id/toolbarUrlView";
    int before=Window.calls;
    send(browser(pkg,id,"example.org",false),browser(pkg,id,"example.org",false),pkg,2000);
    assertEquals(before+1,Window.calls);
    assertFalse(ScreenDetector.watches(service,"other.application"));
  }
  @Test public void keywordBackRequiresSameBlockedScreenAndCommittedToolbar() throws Exception {
    JSONObject rules=new JSONObject().put("web",true).put("adult",false).put("banner",false)
        .put("keywords","free games\nshorts").put("allow","health.example.org");
    FeedBlocker.configure(service,rules);
    String pkg="com.android.chrome",id=pkg+":id/url_bar";
    String search="https://www.google.com/search?q=Free+GAMES+today&token=private";
    String clear="https://www.google.com/search?q=education";
    FeedBlocker.browserProbe(service);
    send(browser(pkg,id,search,false),browser(pkg,id,clear,false),pkg,1800);
    send(browser(pkg,id,"health.example.org/shorts",false),browser(pkg,id,"health.example.org/shorts",false),pkg,1800);
    send(browser(pkg,id,search,true),browser(pkg,id,search,true),pkg,1800);
    assertEquals(0,Window.calls);
    send(browser(pkg,id,search,false),browser(pkg,id,search,false),pkg,1800);
    assertEquals(1,Window.calls);
    assertFalse(FeedBlocker.status(service).contains("token=private"));
    String path="example.org/shorts/video";
    send(browser(pkg,id,path,false),browser(pkg,id,path,false),pkg,1800);
    assertEquals(2,Window.calls);
    assertEquals(2,Protection.today(service,"web"));
    FeedBlocker.configure(service,rules.put("keywordEnabled",false));
    send(browser(pkg,id,path,false),browser(pkg,id,path,false),pkg,1800);
    FeedBlocker.configure(service,rules.put("keywordEnabled",true).put("mode","focus"));
    send(browser(pkg,id,search,false),browser(pkg,id,search,false),pkg,1800);
    assertEquals(2,Window.calls);
  }

  @Test public void simulatedHourWithBackgroundAndSwitches() throws Exception {
    configure(true,true);
    for(int minute=0;minute<61;minute++) {
      String pkg=minute%2==0?INSTAGRAM:YOUTUBE;
      show(pkg,"different.app");
      show(pkg,pkg);
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(60));
      assertEquals(minute+1,Window.calls);
    }
    assertEquals(31,Protection.today(service,"reels"));
    assertEquals(30,Protection.today(service,"shorts"));
  }
}
