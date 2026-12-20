package life.os.mobile;

import android.app.Activity;
import android.app.KeyguardManager;
import android.net.Uri;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.LinearLayout;
import org.json.JSONObject;

/** Use the APK's own IndexedDB origin while keeping the calling app in view. */
final class PanelExpense {
  interface Listener { void result(String state, JSONObject response); }
  private static final String ORIGIN = "https://appassets.androidplatform.net";
  private static final String PAGE = ORIGIN + "/quick.html";
  private WebView worker;
  private WebMessagePort port;

  void start(Activity host, LinearLayout root, String text, Listener listener) {
    worker = new WebView(host);
    // The worker is data-only for its entire lifetime. It never becomes the
    // visible form or participates in input focus or WebView zoom.
    worker.setBackgroundColor(0);
    worker.setAlpha(0.01f);
    worker.setEnabled(false);
    worker.setFocusable(false);
    worker.setImportantForAccessibility(WebView.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    root.addView(worker, LinearLayout.LayoutParams.MATCH_PARENT, 1);
    WebSettings settings = worker.getSettings();
    settings.setJavaScriptEnabled(true);
    settings.setDomStorageEnabled(true);
    settings.setAllowContentAccess(false);
    settings.setAllowFileAccess(false);
    worker.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        return true;
      }

      @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
        Uri uri = request.getUrl();
        if ("https".equals(uri.getScheme()) && "appassets.androidplatform.net".equals(uri.getEncodedAuthority()))
          return AppAssets.serve(host,request,"quick.html");
        // External requests are limited by the packaged page's connect-src policy.
        return null;
      }

      @Override public void onPageFinished(WebView view,String url) {
        if (worker!=view || port!=null || !PAGE.equals(url) || !host.hasWindowFocus()
            || host.getSystemService(KeyguardManager.class).isDeviceLocked()) return;
        WebMessagePort[] pipe = view.createWebMessageChannel();
        port = pipe[0];
        port.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
          @Override public void onMessage(WebMessagePort sender, WebMessage message) {
            if (worker!=view || host.isFinishing() || host.isDestroyed()) return;
            if (host.getSystemService(KeyguardManager.class).isDeviceLocked()) { host.finish(); return; }
            JSONObject response;
            try { response=new JSONObject(message.getData()); }
            catch (Exception invalid) { listener.result("failed",new JSONObject()); return; }
            if ("widget".equals(response.optString("state"))) {
              ExpenseWidgetProvider.refreshFigures(host,response.optJSONObject("fields"));
              return;
            }
            listener.result(response.optString("state"),response);
          }
        });
        view.postWebMessage(new WebMessage(text,new WebMessagePort[]{pipe[1]}),Uri.parse(ORIGIN));
      }
    });
    worker.loadUrl(PAGE);
  }

  void save(JSONObject entry) {
    if (port!=null) port.postMessage(new WebMessage(entry.toString()));
  }

  void undo() {
    if (port!=null) port.postMessage(new WebMessage("undo"));
  }

  void close() {
    if (port!=null) { port.close(); port=null; }
    if (worker!=null) {
      if (worker.getParent() instanceof ViewGroup) ((ViewGroup)worker.getParent()).removeView(worker);
      worker.destroy();
      worker=null;
    }
  }
}
