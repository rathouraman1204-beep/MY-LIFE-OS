package life.os.mobile;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;

/** Optional HTTPS reader. No bridge to Life OS, scripts, uploads or external intents. */
public final class ProtectedBrowser extends Activity {
  private WebView page;
  private FrameLayout root;
  private EditText input;
  private TextView status;
  private ProtectionPanel block;
  private final Runnable boundary=this::recheckPage;
  private int dp(int d) {return Math.round(d*getResources().getDisplayMetrics().density);}
  @Override public void onCreate(Bundle saved) {
    super.onCreate(saved);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    if (!Protection.enabled(this,"web")) {finish();return;}
    root=new FrameLayout(this);
    root.setFitsSystemWindows(true);
    LinearLayout body=new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    root.addView(body);
    LinearLayout bar=new LinearLayout(this);
    Button close=new Button(this);
    close.setText("×");
    close.setContentDescription("Close reader");
    close.setOnClickListener(v->finish());
    bar.addView(close,dp(48),dp(52));
    input=new EditText(this);
    input.setHint("Website or search");
    input.setSingleLine(true);
    input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    input.setImeOptions(EditorInfo.IME_ACTION_GO|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    input.setOnEditorActionListener((v,id,event)->{go();return true;});
    input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    bar.addView(input,new LinearLayout.LayoutParams(0,dp(52),1));
    Button go=new Button(this);
    go.setText("Go");
    go.setOnClickListener(v->go());
    bar.addView(go,dp(58),dp(52));
    body.addView(bar);
    status=new TextView(this);
    status.setPadding(dp(14),dp(9),dp(14),dp(10));
    body.addView(status);
    page=new WebView(this);
    page.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    WebSettings settings=page.getSettings();
    settings.setAllowContentAccess(false);
    settings.setAllowFileAccess(false);
    settings.setJavaScriptEnabled(false);
    settings.setGeolocationEnabled(false);
    settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
    settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    CookieManager.getInstance().setAcceptThirdPartyCookies(page,false);
    page.setWebViewClient(new WebViewClient(){
      @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request) {
        if (!request.isForMainFrame()) return true;
        return !permitted(request.getUrl().toString());
      }
      @Override public void onPageStarted(WebView view,String url,Bitmap icon) {
        if (!permitted(url)) {
          view.stopLoading();
          view.setVisibility(View.INVISIBLE);
        } else {
          view.setVisibility(View.VISIBLE);
          watchPage();
        }
      }
      @Override public void onReceivedError(WebView view,WebResourceRequest r,WebResourceError error) {
        if (r.isForMainFrame()) status.setText("Page unavailable. Check your connection or try another address.");
      }
    });
    body.addView(page,new LinearLayout.LayoutParams(-1,0,1));
    setContentView(root);
    status.setText("Life OS reader · HTTPS only. Searches go to DuckDuckGo with strict filtering. Scripts are disabled.");
  }
  private void go() {
    String text=input.getText().toString().trim();
    if (text.isEmpty()) return;
    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
    input.clearFocus();
    String url=text;
    if (!text.contains("://")) {
      if (!text.contains(" ") && DomainRules.address(text)!=null) url="https://"+text;
      else url="https://safe.duckduckgo.com/html/?kp=1&q="+Uri.encode(text);
    }
    if (permitted(url)) page.loadUrl(url);
  }

  private boolean permitted(String url) {
    if (block!=null || isFinishing()) return false;
    DomainRules.Address address=DomainRules.address(url,Protection.settings(this).keywords);
    if (address==null || !url.startsWith("https://") || url.contains("\\") ||
        !address.host.equals(DomainRules.normalize(Uri.parse(url).getHost())) ||
        Uri.parse(url).getUserInfo()!=null || address.host.equals("appassets.androidplatform.net")) {
      status.setText("Only valid HTTPS websites can open here.");
      return false;
    }
    if (!checkPolicy(address)) return false;
    input.setText(address.host);
    status.setText(Protection.active(this)?"Life OS reader · Website rules on":"Life OS reader · Outside protection hours");
    return true;
  }

  private boolean checkPolicy(DomainRules.Address address) {
    boolean active=Protection.active(this);
    Protection.Hit hit=Protection.site(this,address);
    if (hit==null && active && Protection.settings(this).adult && !Protection.listReady()) {
      Protection.load(this);
      status.setText("Website list unavailable or still loading. Try again shortly.");
      return false;
    }
    if (active && hit!=null && !Protection.allowed(hit)) {
      Protection.count(this,"web");
      input.setText("");
      status.setText("Website blocked. Try another address.");
      block=new ProtectionPanel(this,hit,false,this::dismiss);
      root.addView(block);
      return false;
    }
    return true;
  }

  // A pass must expire even if the user leaves the page open. No polling.
  private void watchPage() {
    page.removeCallbacks(boundary);
    long delay=Protection.active(this)?Protection.remainingAccess():Protection.nextStart(this);
    if (delay>0) page.postDelayed(boundary,delay+50);
  }
  private void recheckPage() {
    if (page==null || page.getVisibility()!=View.VISIBLE || isFinishing()) return;
    DomainRules.Address address=DomainRules.address(page.getUrl(),Protection.settings(this).keywords);
    if (address==null) return;
    if (block!=null || !checkPolicy(address)) {
      page.stopLoading();
      page.setVisibility(View.INVISIBLE);
    } else watchPage();
  }
  @Override protected void onResume() {
    super.onResume();
    recheckPage();
  }
  @Override protected void onPause() {
    if (page!=null) page.removeCallbacks(boundary);
    super.onPause();
  }

  private void dismiss() {
    if(block!=null)root.removeView(block);
    block=null;
    recheckPage();
  }
  @Override public void onBackPressed() {
    if (block!=null) dismiss();
    else if (page!=null && page.canGoBack()) page.goBack();
    else finish();
  }
  @Override protected void onDestroy() {
    if (page!=null) {
      ((ViewGroup)page.getParent()).removeView(page);
      page.clearHistory();
      page.destroy();
    }
    super.onDestroy();
  }
}
