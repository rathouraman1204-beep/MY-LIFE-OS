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
      ids.put(pkg,new String[]{"url_bar","location_bar_url"});
    ids.put("org.mozilla.firefox",new String[]{"mozac_browser_toolbar_url_view","toolbarUrlView","toolbar_url_view"});
    ids.put("com.sec.android.app.sbrowser",new String[]{"location_bar_edit_text","url_bar"});
    for (String pkg:new String[]{"com.vivo.browser","com.android.browser"})
      ids.put(pkg,new String[]{"url_bar","address_bar","url_edit_text","address_bar_text"});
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

  // Diagnostics are bounded, anonymous and memory-only. Never keep a node or an address.
  static final class Observation {
    int nodes,selected,ids;
    boolean editing,bar,conflict;
    String signal="";
  }

  static DomainRules.Address address(AccessibilityNodeInfo root,String pkg,Observation info,boolean strict) {
    return address(root,pkg,info,strict,KeywordRules.NONE);
  }
  static DomainRules.Address address(AccessibilityNodeInfo root,String pkg,Observation info,boolean strict,KeywordRules keywords) {
    String[] names=BROWSERS.get(pkg);
    if (names==null || !pkg.equals(String.valueOf(root.getPackageName()))) return null;
    for (String name:names) {
      String id=pkg+":id/"+name;
      List<AccessibilityNodeInfo> nodes;
      try { nodes=root.findAccessibilityNodeInfosByViewId(id); }
      catch(IllegalStateException unavailable) {
        // A window snapshot may not support indexed queries. Only try its
        // bounded native toolbar tree, with the same visibility checks.
        break;
      }
      if (nodes==null) continue;
      try {
        for (AccessibilityNodeInfo n:nodes) {
          DomainRules.Address value=toolbar(n,pkg,id,info,strict,keywords);
          if (value!=null || info.editing) return value;
        }
      } finally { for (AccessibilityNodeInfo n:nodes) n.recycle(); }
    }
    // Some WebViews/browser variants omit indexed ID lookups or use a library resource
    // namespace. Inspect only native chrome and exact toolbar IDs, never page descendants.
    return chrome(root,pkg,names,info,strict,keywords,0);
  }

  private static boolean page(AccessibilityNodeInfo node) {
    String cls=String.valueOf(node.getClassName());
    return cls.endsWith("WebView") || cls.endsWith("ContentView") || cls.endsWith("GeckoView");
  }
  private static DomainRules.Address chrome(AccessibilityNodeInfo n,String pkg,String[] names,Observation info,boolean strict,KeywordRules keywords,int depth) {
    if (++info.nodes>72 || depth>14 || page(n) || n.isPassword() || !pkg.equals(String.valueOf(n.getPackageName()))) return null;
    String id=n.getViewIdResourceName();
    if(id!=null) {
      int sep=id.indexOf(":id/");
      if(sep>0) {
        String suffix=id.substring(sep+4);
        for(String name:names) if(name.equals(suffix)) return toolbar(n,pkg,id,info,strict,keywords);
      }
    }
    if(n.isEditable()) return null;
    int count=Math.min(n.getChildCount(),72-info.nodes);
    for(int i=0;i<count && info.nodes<72;i++){
      AccessibilityNodeInfo child=n.getChild(i);
      if(child==null){info.nodes++;continue;}
      try {
        DomainRules.Address result=chrome(child,pkg,names,info,strict,keywords,depth+1);
        if(result!=null || info.editing) return result;
      } finally {child.recycle();}
    }
    return null;
  }
  static DomainRules.Address toolbar(AccessibilityNodeInfo n,String pkg,String id) {
    return toolbar(n,pkg,id,new Observation(),false,KeywordRules.NONE);
  }
  private static DomainRules.Address toolbar(AccessibilityNodeInfo n,String pkg,String id,Observation info,boolean strict,KeywordRules keywords) {
    if (!pkg.equals(String.valueOf(n.getPackageName())) || !id.equals(n.getViewIdResourceName())
        || n.isPassword() || !n.isVisibleToUser() || page(n) || inPage(n)) return null;
    info.bar=true;
    if(n.isFocused() || n.isShowingHintText()) {info.editing=true;return null;}
    return DomainRules.display(n.getText(),strict,keywords);
  }
  private static boolean inPage(AccessibilityNodeInfo bar) {
    AccessibilityNodeInfo parent=bar.getParent();
    for(int i=0;parent!=null && i<24;i++) {
      AccessibilityNodeInfo node=parent;
      try {
        if(page(node)) return true;
        parent=node.getParent();
      } finally { node.recycle(); }
    }
    if(parent!=null) {parent.recycle();return true;}
    return false;
  }

  private static final java.util.regex.Pattern TAB=java.util.regex.Pattern.compile(
      "(?:bottom_|main_)?(?:nav(?:igation)?_|tab_)?(stories|story|spotlight|discover|camera|chats?|friends|map|conversation)(?:_nav_button|_tab_button|_tab|_button|_nav|_icon|_item)?");
  private static final java.util.regex.Pattern VIEWER=java.util.regex.Pattern.compile(
      "(?:snap_)?(spotlight|story|stories|discover)_(viewer|player|playback|feed|fragment|page|pager|view_pager)(?:_container|_root|_pager)?");
  private static final java.util.regex.Pattern ESSENTIAL=java.util.regex.Pattern.compile(
      "(chat|conversation|camera|friends_feed)_(root|container|fragment|viewfinder)");
  private static final java.util.regex.Pattern TAB_LABEL=java.util.regex.Pattern.compile(
      "(?:selected[, ]+)?(stories|spotlight|discover|camera|chats?|map)(?:[, ]+(?:tab|selected|[1-9] of [1-9]))*");
  private static String section(String name){
    if("story".equals(name)) return "stories";
    if("stories".equals(name)||"discover".equals(name)||"spotlight".equals(name)) return name;
    return "essential";
  }
  static String snapSignal(String id,boolean selected,boolean large) {
    if (id==null) return null;
    if(selected && (id.contains("tab") || id.contains("nav"))) {
      java.util.regex.Matcher tab=TAB.matcher(id);
      if(tab.matches()) return section(tab.group(1));
    }
    if(!large) return null;
    if(ESSENTIAL.matcher(id).matches()) return "essential";
    java.util.regex.Matcher viewer=VIEWER.matcher(id);
    if(!viewer.matches()) return null;
    String key=section(viewer.group(1));
    if("stories".equals(key) && !Arrays.asList("viewer","player","playback").contains(viewer.group(2))) return null;
    return key;
  }

  private final Observation info;
  private String found;
  private ScreenDetector(Observation info){this.info=info;}
  static String snap(AccessibilityNodeInfo root) {return snap(root,new Observation());}
  static String snap(AccessibilityNodeInfo root,Observation info) {
    Rect frame=new Rect();
    root.getBoundsInScreen(frame);
    if(frame.isEmpty()) return "unknown";
    ScreenDetector scan=new ScreenDetector(info);
    scan.walk(root,frame,0,0);
    if(info.conflict || scan.found==null) return "unknown";
    return scan.found;
  }

  private void accept(String key,String method) {
    if(key==null) return;
    if(found!=null && !found.equals(key)) info.conflict=true;
    found=key;
    info.signal=method;
  }
  private static String tabLabel(AccessibilityNodeInfo n,boolean requireTab) {
    CharSequence text=n.getContentDescription();
    if(text==null || text.length()>56) return null;
    String label=text.toString().trim().toLowerCase(Locale.ROOT);
    // Some navigation bars expose a single selected, clickable View with no
    // button class, children or ID. Require explicit tab semantics for these.
    if(requireTab && !label.contains("tab")) return null;
    java.util.regex.Matcher match=TAB_LABEL.matcher(label);
    return match.matches()?section(match.group(1)):null;
  }

  // Selection can sit on a checked parent while the icon or label is a child.
  // Propagate only inside a compact selected navigation control, never across a feed.
  private void walk(AccessibilityNodeInfo n,Rect frame,int depth,int inherited) {
    info.nodes++;
    if(depth>22 || info.conflict || !Protection.SNAP.equals(String.valueOf(n.getPackageName()))
        || n.isEditable() || n.isPassword() || page(n)) return;
    int pass=0;
    if(n.isVisibleToUser()) {
      Rect r=new Rect();
      n.getBoundsInScreen(r);
      if(r.intersect(frame)) {
        boolean large=r.width()>=frame.width()*.6 && r.height()>=frame.height()*.58;
        String resource=n.getViewIdResourceName();
        String prefix=Protection.SNAP+":id/";
        String id=resource!=null && resource.startsWith(prefix)?resource.substring(prefix.length()).toLowerCase(Locale.ROOT):null;
        if(id!=null) info.ids++;
        AccessibilityNodeInfo.CollectionItemInfo item=n.getCollectionItemInfo();
        boolean selected=n.isSelected() || (n.isCheckable() && n.isChecked()) || (item!=null && item.isSelected());
        boolean nav=id!=null && (id.contains("nav") || id.contains("tab"));
        boolean compact=r.height()<frame.height()*.28 && r.width()<frame.width()*.68;
        boolean control=selected && compact && (nav || item!=null || n.isClickable() || n.isCheckable());
        if(selected) info.selected++;
        accept(snapSignal(id,selected,large),large?"viewer":"tab");
        if(compact && (control || inherited>0)) {
          if(id!=null) {
            java.util.regex.Matcher m=TAB.matcher(id);
            if(m.matches()) accept(section(m.group(1)),"selected control");
          }
          // Do not inspect captions, content text, search fields or messages.
          String cls=String.valueOf(n.getClassName());
          boolean structural=nav || inherited>0 || item!=null || cls.endsWith("Button") || n.isCheckable()
              || (n.isClickable() && n.getChildCount()>0);
          if(structural || n.isClickable()) accept(tabLabel(n,!structural),"selected label");
          pass=control?2:inherited-1;
        }
      }
    }
    for(int i=0;i<n.getChildCount() && info.nodes<180 && !info.conflict;i++) {
      AccessibilityNodeInfo child=n.getChild(i);
      if(child==null) { info.nodes++;continue; }
      try {walk(child,frame,depth+1,pass);} finally {child.recycle();}
    }
  }
}
