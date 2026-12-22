package life.os.mobile;

import android.Manifest;
import android.app.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.webkit.*;
import android.widget.Toast;
import android.widget.FrameLayout;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity {
  private static final String HOST = "appassets.androidplatform.net", BASE = "https://" + HOST;
  private WebView web;
  private AnswerReader reader;
  private void endSpeech() {
    if (web!=null) web.post(() -> {
      if (web!=null) web.evaluateJavascript("window.dispatchEvent(new Event('lifeos-voice-end'))",null);
    });
  }
  private boolean notificationsAllowed;
  private GeolocationPermissions.Callback locationCallback;
  private String locationOrigin;
  private String nextToken, exportText;
  private ValueCallback<Uri[]> fileChoice;
  private final BroadcastReceiver changed =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
          refresh();
        }
      };

  private boolean local(Uri u) {
    return "https".equals(u.getScheme()) && HOST.equals(u.getEncodedAuthority());
  }

  private String safeRoute(String raw) {
    if (raw == null || !raw.startsWith("/")) return "/";
    return raw;
  }

  @Override
  public void onCreate(Bundle saved) {
    super.onCreate(saved);
    Timers.channels(this);
    reader=new AnswerReader(this,this::endSpeech);
    web = new WebView(this);
    web.setBackgroundColor(0xff18171c);
    // Padding on a WebView does not resize its fixed-position CSS viewport.
    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(0xff18171c);
    new WindowFit(this, root);
    root.addView(web, new FrameLayout.LayoutParams(-1,-1));
    // Some WebViews leave visualViewport stale even after their native view shrinks.
    web.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
      if (b-t!=ob-ot || r-l!=or-ol) publishHeight();
    });
    setContentView(root);
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    web.getSettings().setAllowFileAccess(false);
    web.getSettings().setAllowContentAccess(false);
    web.setWebViewClient(
        new WebViewClient() {
          @Override public void onPageFinished(WebView v, String url) { publishHeight(); }

          @Override
          public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            Uri target = r.getUrl();
            if (local(target)) return false;
            // Open tapped HTTPS citations outside the privileged app WebView.
            if (r.isForMainFrame() && r.hasGesture() && "https".equals(target.getScheme())
                && target.getHost() != null && target.getUserInfo() == null) {
              try {
                startActivity(new Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE));
              } catch (ActivityNotFoundException missing) {
                Toast.makeText(MainActivity.this, "No browser available", Toast.LENGTH_SHORT).show();
              }
            }
            return true;
          }

          @Override
          public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            if (!local(r.getUrl())) return null;
            return AppAssets.serve(MainActivity.this, r, "index.html");
          }
        });
    web.setWebChromeClient(
        new WebChromeClient() {
          @Override
          public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
            if (!local(Uri.parse(origin)) || locationCallback != null) {
              callback.invoke(origin,false,false);
            } else if (Places.precise(MainActivity.this)) {
              callback.invoke(origin,true,false);
            } else {
              locationCallback=callback;
              locationOrigin=origin;
              requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION},6);
            }
          }

          @Override
          public boolean onJsPrompt(
              WebView v, String url, String message, String value, JsPromptResult result) {
            if (!local(Uri.parse(url)) || !message.startsWith("lifeos:")) {
              result.cancel();
              return true;
            }
            try {
              result.confirm(command(message.substring(7), value));
            } catch (Exception e) {
              result.cancel();
              Toast.makeText(
                      MainActivity.this, "Could not complete this action", Toast.LENGTH_SHORT)
                  .show();
            }
            return true;
          }

          @Override
          public boolean onShowFileChooser(
              WebView v, ValueCallback<Uri[]> callback, FileChooserParams p) {
            if (fileChoice != null) fileChoice.onReceiveValue(null);
            fileChoice = callback;
            startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*"),
                3);
            return true;
          }
        });
    IntentFilter f = new IntentFilter(Timers.ACTION + "changed");
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(changed, f, Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(changed, f);
    boolean fromAlert = (Timers.ACTION + "open").equals(getIntent().getAction());
    nextToken = fromAlert ? getIntent().getStringExtra("next") : null;
    String route = fromAlert ? safeRoute(getIntent().getStringExtra("route")) : "/";
    if (fromAlert && route.equals("/") && nextToken != null) route = "/growth/timer";
    web.loadUrl(BASE + route);
  }

  private String command(String name, String value) throws JSONException {
    SharedPreferences p = Timers.prefs(this);
    switch (name) {
      case "protection_appearance":
        ProtectionPanel.appearance(this,new JSONObject(value));
        return "ok";
      case "protected_reader":
        if (!Protection.enabled(this,"web")) return "";
        startActivity(new Intent(this,ProtectedBrowser.class));
        return "ok";
      case "feed_preview":
        ProtectionPanel.preview(this);
        return "ok";
      case "browser_probe":
        return FeedBlocker.browserProbe(this);
      case "snap_probe":
        return FeedBlocker.probe(this);
      case "feed_status":
        return FeedBlocker.status(this);
      case "feed_config":
        return FeedBlocker.configure(this, new JSONObject(value));
      case "feed_access":
        return PermissionManager.open(this,"access");
      case "protection_setting":
        return PermissionManager.open(this,value);
      case "protection_monitor":
        if ("on".equals(value)) ServiceHealthManager.enable(this);
        else if ("off".equals(value)) ServiceHealthManager.disable(this);
        else return "";
        return FeedBlocker.status(this);
      case "protection_check":
        if (FeedBlocker.connected()) FeedBlocker.restore();
        ServiceHealthManager.check(this,true);
        return FeedBlocker.status(this);
      case "voice_panel":
        if (getSystemService(KeyguardManager.class).isDeviceLocked()) return "";
        startActivity(new Intent(this,AssistActivity.class).setAction(Intent.ACTION_ASSIST)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return "ok";
      case "assistant_pending":
        return !getSystemService(KeyguardManager.class).isDeviceLocked()
            && AssistantRequest.pending(SystemClock.elapsedRealtime()) ? "yes" : "";
      case "assistant_take":
        if (getSystemService(KeyguardManager.class).isDeviceLocked()) return "";
        if (!hasWindowFocus()) return "";
        boolean spoken=AssistantRequest.isVoice();
        String draft=AssistantRequest.take(SystemClock.elapsedRealtime());
        return draft==null ? "" : new JSONObject().put("text",draft).put("spoken",spoken).toString();
      case "expense_saved":
        if (hasWindowFocus() && !getSystemService(KeyguardManager.class).isDeviceLocked()) {
          try {
            android.media.ToneGenerator tone = new android.media.ToneGenerator(
                android.media.AudioManager.STREAM_MUSIC, 36);
            new Handler(Looper.getMainLooper()).postDelayed(tone::release, 350);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 140);
          } catch (RuntimeException ignored) {
            // Media output can be unavailable during calls. The receipt is still valid.
          }
        }
        return "";
      case "read_answer":
        if (value==null || value.isEmpty()) { reader.stop(); endSpeech(); return ""; }
        if (!hasWindowFocus()) return "";
        return reader.read(value)?"ok":"";
      case "assistant_settings":
        try {
          startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));
        } catch (ActivityNotFoundException missing) {
          startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        }
        return "ok";
      case "places":
        Places.configure(this,new JSONObject(value));
        return "";
      case "places_health":
        return Places.status(this);
      case "places_settings":
        startActivity("gps".equals(value) ? new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
        return "";
      case "places_status":
        return Places.enabled(this)?"on":"off";
      case "places_toggle":
        return Places.toggle(this,"on".equals(value));
      case "places_clear":
        Places.prefs(this).edit().clear().apply();
        Places.register(this);
        return "";
      case "place_work_state":
        Places.workState(this,new JSONObject(value));
        return "";
      case "place_dismiss":
        if (value.equals(new JSONObject(Places.prefs(this).getString("pending","{}")).optString("id")))
          Places.cancelWork(this);
        return "";
      case "place_skipped":
        SharedPreferences work=Places.prefs(this);
        String skipped=work.getString("skipped","");
        work.edit().remove("skipped").apply();
        return skipped;
      case "place_history":
        return Places.prefs(this).getString("history","[]");
      case "place_home_seen":
        Places.homeSeen(this,value);
        return "";
      case "place_alert":
        return Places.foregroundAlert(this,new JSONObject(value));
      case "place_home":
        SharedPreferences places=Places.prefs(this);
        if (!Places.enabled(this) || !places.getString("homePending","").equals(getIntent().getStringExtra("homeId"))
            || System.currentTimeMillis()-places.getLong("homeAt",0)>900000L) return "";
        places.edit().remove("homePending").apply();
        return "review";
      case "place_event":
        return Places.consume(this,getIntent(),value);
      case "state":
        return Timers.read(this).toString();
      case "write":
        Timers.save(this, new JSONObject(value));
        return "";
      case "next":
        String next = nextToken;
        nextToken = null;
        JSONObject s = Timers.read(this);
        return next != null
                && next.equals(Timers.token(s))
                && "running".equals(s.optString("status"))
                && Timers.due(s) <= System.currentTimeMillis()
            ? "yes"
            : "";
      case "settings":
        return new JSONObject()
            .put("enabled", p.getBoolean("enabled", false))
            .put("allowed", getSystemService(NotificationManager.class).areNotificationsEnabled())
            .put("exact", Timers.exact(this))
            .put("audioImport", Build.VERSION.SDK_INT >= 29)
            .put("pin", AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported())
            .toString();
      case "sounds":
        return AlertSounds.describe(this);
      case "sound_settings":
      case "sound_test":
        return AlertSounds.select(this,value,"sound_test".equals(name));
      case "sound_import":
        if (Build.VERSION.SDK_INT < 29) return "unsupported";
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            .setType("audio/*"), 12);
        return "ok";
      case "pin_timer":
        AppWidgetManager widgets = AppWidgetManager.getInstance(this);
        return widgets.isRequestPinAppWidgetSupported()
            && widgets.requestPinAppWidget(TimerWidgetProvider.component(this), null, null) ? "ok" : "manual";
      case "toggle":
        boolean enable = "on".equals(value);
        p.edit().putBoolean("enabled", enable).apply();
        if (enable
            && Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED)
          requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
        if (!enable)
          getSystemService(AlarmManager.class)
              .cancel(Timers.signal(this, "due", Timers.token(Timers.read(this))));
        else Reminders.scheduleStored(this);
        Timers.render(this, Timers.read(this));
        return "";
      case "test_alert":
        return Timers.sendTestLockScreenAlert(this);
      case "permission":
        startActivity(
            new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        return "";
      case "exact":
        if (!Timers.exact(this))
          startActivity(
              new Intent(
                  Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                  Uri.parse("package:" + getPackageName())));
        return "";
      case "widgets":
        if (value != null && !value.isEmpty()) {
          TodoWidgetProvider.prefs(this).edit().putString("snapshot", value).apply();
          TodoWidgetProvider.updateAll(this);
          ExpenseWidgetProvider.updateAll(this);
        }
        return "ok";
      case "consume_widget_toggles":
        SharedPreferences wp = TodoWidgetProvider.prefs(this);
        String pending = wp.getString("pendingToggles", "[]");
        if (!"[]".equals(pending)) {
          wp.edit().putString("pendingToggles", "[]").apply();
        }
        return pending;
      case "reminders":
        if (value != null && !value.isEmpty()) {
          Reminders.saveAndSchedule(this, new JSONArray(value));
        }
        return "ok";
      case "export":
        JSONObject data = new JSONObject(value);
        exportText = data.getString("text");
        startActivityForResult(
            new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(data.getString("mime"))
                .putExtra(Intent.EXTRA_TITLE, data.getString("name")),
            4);
        return "";
      default:
        throw new IllegalArgumentException();
    }
  }

  private void publishHeight() {
    if (web!=null && web.getHeight()>0)
      web.evaluateJavascript("window.lifeOSHeightPx="+web.getHeight()
          +";window.dispatchEvent(new Event('lifeos-viewport'))",null);
  }

  private void refresh() {
    publishHeight();
    if (web != null)
      web.evaluateJavascript("window.dispatchEvent(new Event('lifeos-android'))", null);
  }

  @Override
  public void onWindowFocusChanged(boolean focused) {
    super.onWindowFocusChanged(focused);
    if (focused && AssistantRequest.pending(SystemClock.elapsedRealtime())) refresh();
  }

  @Override
  public void onResume() {
    super.onResume();
    Places.foreground=true;
    ServiceHealthManager.check(this,true);
    try {
      Timers.render(this, Timers.read(this));
      boolean allowed = getSystemService(NotificationManager.class).areNotificationsEnabled();
      if (allowed && !notificationsAllowed) Reminders.scheduleStored(this);
      notificationsAllowed = allowed;
    } catch (JSONException ignored) {
    }
    refresh();
  }

  @Override public void onPause() {
    Places.foreground=false;
    reader.stop();
    endSpeech();
    super.onPause();
  }

  @Override
  public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(request, permissions, results);
    if (request==6 && locationCallback!=null) {
      locationCallback.invoke(locationOrigin,Places.precise(this),false);
      locationCallback=null;
    }
    try {
      Timers.render(this, Timers.read(this));
      Reminders.scheduleStored(this);
    } catch (JSONException ignored) {
    }
    refresh();
  }

  @Override
  public void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    if (!(Timers.ACTION + "open").equals(i.getAction())) { refresh(); return; }
    nextToken = i.getStringExtra("next");
    String route = safeRoute(i.getStringExtra("route"));
    if (route.equals("/") && nextToken != null) route = "/growth/timer";
    String quoted = JSONObject.quote(route);
    web.evaluateJavascript(
        "if((location.pathname+location.search)!=" + quoted + "){history.pushState({},''," + quoted + ");dispatchEvent(new"
            + " PopStateEvent('popstate'))}dispatchEvent(new Event('lifeos-android'))",
        null);
  }

  @Override
  public void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);
    Uri uri = res == RESULT_OK && data != null ? data.getData() : null;
    if (req == 12 && uri != null) AlertSounds.importFile(this, uri);
    if (req == 3 && fileChoice != null) {
      fileChoice.onReceiveValue(uri == null ? null : new Uri[] {uri});
      fileChoice = null;
    }
    if (req == 4 && uri != null && exportText != null) {
      try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
        if (out == null) throw new IOException();
        out.write(exportText.getBytes(StandardCharsets.UTF_8));
        Toast.makeText(this, "File saved", Toast.LENGTH_SHORT).show();
      } catch (IOException e) {
        Toast.makeText(this, "Could not save file", Toast.LENGTH_LONG).show();
      }
    }
    if (req == 4) exportText = null;
  }

  @Override
  public void onBackPressed() {
    if (web.canGoBack()) web.goBack();
    else super.onBackPressed();
  }

  @Override
  public void onDestroy() {
    reader.release();
    unregisterReceiver(changed);
    if (web != null) {
      if (web.getParent() instanceof ViewGroup) ((ViewGroup)web.getParent()).removeView(web);
      web.destroy();
      web = null;
    }
    super.onDestroy();
  }
}
