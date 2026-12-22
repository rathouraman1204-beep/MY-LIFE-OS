package life.os.mobile;

import android.content.Context;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

/** Read only visible navigation controls. Unknown layouts fail open. */
final class ScreenDetector {
  static final Map<String,String[]> BROWSERS;
  static {
    Map<String,String[]> ids=new LinkedHashMap<>();
    for (String pkg:new String[]{"com.android.chrome","com.chrome.beta","com.brave.browser","com.microsoft.emmx"})
      ids.put(pkg,new String[]{"url_bar"});
    ids.put("org.mozilla.firefox",new String[]{"mozac_browser_toolbar_url_view","toolbarUrlView"});
    ids.put("com.sec.android.app.sbrowser",new String[]{"location_bar_edit_text","url_bar"});
    BROWSERS=Collections.unmodifiableMap(ids);
  }
  static boolean snapchat(Context c) {
    return Protection.enabled(c,"snap") || Protection.enabled(c,"stories")
        || Protection.enabled(c,"discover") || Protection.enabled(c,"spotlight");
  }
  static String key(String pkg) {
    if (Protection.SNAP.equals(pkg)) return "snap";
    if (BROWSERS.containsKey(pkg)) return "web";
    return FeedRules.key(pkg);
  }
  static boolean watches(Context c,String pkg) {
    String key=key(pkg);
    return key!=null && ("snap".equals(key)?snapchat(c):Protection.enabled(c,key));
  }

  // Never walk web page contents, editable fields or keyboard events. Only inspect
  // a committed, non-focused browser toolbar belonging to the foreground package.
  static DomainRules.Address address(AccessibilityNodeInfo root,String pkg) {
    String[] names=BROWSERS.get(pkg);
    if (names==null) return null;
    for (String name:names) {
      String id=pkg+":id/"+name;
      List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(id);
      if (nodes==null) continue;
      try {
        for (AccessibilityNodeInfo n:nodes) {
          DomainRules.Address value=toolbar(n,pkg,id);
          if (value!=null) return value;
        }
      } finally { for (AccessibilityNodeInfo n:nodes) n.recycle(); }
    }
    return null;
  }
  static DomainRules.Address toolbar(AccessibilityNodeInfo n,String pkg,String id) {
    if (!pkg.equals(String.valueOf(n.getPackageName())) || !id.equals(n.getViewIdResourceName())
        || n.isPassword() || n.isFocused() || !n.isVisibleToUser() || inPage(n)) return null;
    CharSequence bar=n.getText();
    return bar==null?null:DomainRules.address(bar.toString());
  }
  private static boolean inPage(AccessibilityNodeInfo bar) {
    AccessibilityNodeInfo parent=bar.getParent();
    for(int i=0;parent!=null && i<24;i++) {
      AccessibilityNodeInfo node=parent;
      try {
        if ("android.webkit.WebView".equals(String.valueOf(node.getClassName()))) return true;
        parent=node.getParent();
      } finally { node.recycle(); }
    }
    if(parent!=null) {parent.recycle();return true;}
    return false;
  }

  // IDs vary by Snapchat release. A selected tab or a large dedicated viewer
  // is required. A row, preview, friend avatar or caption cannot match by itself.
  static String snapSignal(String id,boolean selected,boolean large) {
    if (id==null) return null;
    if (selected) {
      if (id.matches("(chat|camera|map|friends|conversation)s?_(tab|nav_button|tab_button)")) return "essential";
      for (String key:new String[]{"stories","spotlight","discover"}) {
        if (id.equals(key+"_tab") || id.equals("tab_"+key) || id.equals(key+"_tab_button")
            || id.equals(key+"_nav_button") || id.equals("bottom_nav_"+key)) return key;
      }
    }
    if (!large) return null;
    if (id.matches("(chat|conversation|camera|friends_feed)_(root|container|fragment|viewfinder)")) return "essential";
    if (id.matches("spotlight_(viewer|feed|player|view_pager|fragment|pager)(_container|_root)?")) return "spotlight";
    if (id.matches("(story|stories)_(viewer|player|playback)(_container|_root|_pager)?")) return "stories";
    if (id.matches("discover_(feed|fragment|page|viewer)(_container|_root)?")) return "discover";
    return null;
  }

  private int left=180;
  private String section;
  private boolean ambiguous;
  static String snap(AccessibilityNodeInfo root) {
    Rect frame=new Rect();
    root.getBoundsInScreen(frame);
    if(frame.isEmpty()) return "unknown";
    ScreenDetector scan=new ScreenDetector();
    scan.walk(root,frame,0);
    if (scan.ambiguous || scan.section==null) return "unknown";
    return scan.section;
  }

  private void walk(AccessibilityNodeInfo node,Rect frame,int depth) {
    left--;
    if (depth>22 || ambiguous || !Protection.SNAP.equals(String.valueOf(node.getPackageName()))) return;
    String resource=node.getViewIdResourceName();
    String prefix=Protection.SNAP+":id/";
    if (node.isVisibleToUser() && !node.isEditable() && !node.isPassword()) {
      Rect r=new Rect();
      node.getBoundsInScreen(r);
      if (r.intersect(frame)) {
        boolean large=r.width()>=frame.width()*.6 && r.height()>=frame.height()*.58;
        String id=resource!=null && resource.startsWith(prefix)?resource.substring(prefix.length()):null;
        String found=snapSignal(id,node.isSelected(),large);
        // Fallback for selected, clickable navigation controls without a stable ID.
        if (found==null && node.isSelected() && node.isClickable() && !large &&
            (String.valueOf(node.getClassName()).endsWith("Button") || (id!=null && (id.contains("tab") || id.contains("nav"))))) {
          CharSequence desc=node.getContentDescription();
          if (desc!=null && desc.length()<28) {
            String label=desc.toString().toLowerCase(Locale.ROOT).replaceFirst(" tab$","");
            if (label.equals("stories") || label.equals("spotlight") || label.equals("discover")) found=label;
            if (label.equals("camera") || label.equals("chat") || label.equals("map")) found="essential";
          }
        }
        if (found!=null) {
          if(section!=null && !section.equals(found)) ambiguous=true;
          section=found;
        }
      }
    }
    for(int i=0;i<node.getChildCount() && left>0 && !ambiguous;i++){
      AccessibilityNodeInfo child=node.getChild(i);
      if(child==null){left--;continue;}
      try { walk(child,frame,depth+1); } finally { child.recycle(); }
    }
  }
}
