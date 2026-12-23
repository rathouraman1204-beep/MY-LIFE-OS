package life.os.mobile;

import android.content.*;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.time.*;
import java.util.*;
import org.json.*;

/** One device-local policy for app sections, whole apps and website hosts. */
final class Protection {
  static final String[] KEYS={"reels","shorts","spotlight","stories","discover","snap","web"};
  static final String MOTTO="Small choices make room for what matters.";
  static final String SNAP="com.snapchat.android";
  static final class Hit {
    final String key, name, reason;
    Hit(String key,String name,String reason) { this.key=key; this.name=name; this.reason=reason; }
    boolean same(Hit other) { return other!=null && key.equals(other.key) && name.equals(other.name); }
  }
  static Hit app(String key) {
    switch(key) {
      case "reels": return new Hit(key,"Instagram","Reels paused");
      case "shorts": return new Hit(key,"YouTube","Shorts paused");
      case "snap": return new Hit(key,"Snapchat","Entire app paused");
      case "spotlight": return new Hit(key,"Snapchat","Spotlight paused");
      case "stories": return new Hit(key,"Snapchat","Stories paused");
      case "discover": return new Hit(key,"Snapchat","Discover paused");
      default: return null;
    }
  }

  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("feed_blocker",Context.MODE_PRIVATE); }
  static boolean enabled(Context c,String key) { return prefs(c).getBoolean(key,false); }
  static final class Settings {
    final boolean temporary, adult, safe, banner;
    final String mode, start, end, message;
    final int cooldown, minutes;
    final DomainRules domains;
    final KeywordRules keywords;
    Settings(SharedPreferences p) {
      temporary=p.getBoolean("temporary",false);
      adult=p.getBoolean("adult",true);
      safe=p.getBoolean("safe",false);
      banner=p.getBoolean("banner",true);
      mode=p.getString("mode","always");
      start=p.getString("start","22:00");
      end=p.getString("end","07:00");
      message=p.getString("message",MOTTO);
      cooldown=p.getInt("cooldown",30);
      minutes=p.getInt("minutes",5);
      keywords=p.getBoolean("keywordEnabled",true)
          ?new KeywordRules(p.getString("keywords",""),p.getBoolean("partialKeywords",false))
          :KeywordRules.NONE;
      domains=new DomainRules(p.getString("allow",""),p.getString("deny",""));
    }
  }
  private static Settings cached;
  static Settings settings(Context c) {
    if (cached==null) cached=new Settings(prefs(c));
    return cached;
  }
  private static volatile Set<String> list=Collections.emptySet();
  private static boolean loading, failed;
  static boolean listReady() { return !list.isEmpty(); }
  static void load(Context context) {
    if (loading || !list.isEmpty()) return;
    Context app=context.getApplicationContext();
    loading=true;
    failed=false;
    new Thread(()->{
      try {
        list=DomainRules.load(app.getResources().openRawResource(R.raw.oisd_nsfw_small));
      } catch (Exception unreadable) { /* expose failure in diagnostics */ }
      new Handler(Looper.getMainLooper()).post(()->{
        loading=false;
        failed=list.isEmpty();
        FeedBlocker.recheck();
      });
    },"LifeOS-domain-list").start();
  }

  static Hit site(Context c,DomainRules.Address address) {
    Settings s=settings(c);
    String reason=s.domains.reason(address,s.adult?list:Collections.emptySet(),s.safe);
    return reason==null?null:new Hit("web",address.host,reason);
  }

  static TimerClock focus(Context c) {
    try {
      TimerClock clock=Timers.clock(Timers.read(c));
      if (clock.running && !clock.finished && !"Break".equals(clock.label)) return clock;
    } catch (JSONException ignored) {}
    return null;
  }
  static boolean scheduled(LocalTime now,LocalTime start,LocalTime end) {
    return start.isBefore(end)?!now.isBefore(start)&&now.isBefore(end):!now.isBefore(start)||now.isBefore(end);
  }
  static long nextStart(Context c) {
    Settings s=settings(c);
    if (!"schedule".equals(s.mode)) return 0;
    ZonedDateTime now=ZonedDateTime.now();
    ZonedDateTime next=now.with(LocalTime.parse(s.start));
    if (!next.isAfter(now)) next=next.plusDays(1);
    return Duration.between(now,next).toMillis()+100;
  }
  static boolean active(Context c) {
    Settings s=settings(c);
    if ("focus".equals(s.mode)) return focus(c)!=null;
    return !"schedule".equals(s.mode) || scheduled(LocalTime.now(),LocalTime.parse(s.start),LocalTime.parse(s.end));
  }

  // Only an active exception needs a target. Discard it on process death or expiry.
  private static Hit grant;
  private static long until;
  private static final Handler clock=new Handler(Looper.getMainLooper());
  private static final Runnable expire=()->{ grant=null; FeedBlocker.recheck(); };
  static boolean allowed(Hit hit) {
    return hit.same(grant) && SystemClock.elapsedRealtime()<until;
  }
  static long remainingAccess() {
    return Math.max(0,until-SystemClock.elapsedRealtime());
  }
  static long cooldown(Context c) {
    return Math.max(0,prefs(c).getLong("nextAccess",0)-System.currentTimeMillis());
  }
  static boolean grant(Context c,Hit hit) {
    Settings s=settings(c);
    if (!s.temporary || cooldown(c)>0 || !enabled(c,hit.key)) return false;
    grant=hit;
    until=SystemClock.elapsedRealtime()+s.minutes*60000L;
    clock.removeCallbacks(expire);
    clock.postDelayed(expire,s.minutes*60000L);
    prefs(c).edit().putLong("nextAccess",System.currentTimeMillis()+(s.minutes+s.cooldown)*60000L).apply();
    return true;
  }
  static int today(Context c,String key) {
    SharedPreferences p=prefs(c);
    return LocalDate.now().toString().equals(p.getString("day","")) ? p.getInt(key+"Count",0) : 0;
  }
  static int total(Context c) {
    int sum=0;
    for (String k:KEYS) sum+=today(c,k);
    return sum;
  }
  static void count(Context c,String key) {
    SharedPreferences p=prefs(c);
    String day=LocalDate.now().toString();
    SharedPreferences.Editor e=p.edit();
    if (!day.equals(p.getString("day",""))) {
      for(String k:KEYS) e.putInt(k+"Count",0);
      e.putString("day",day);
    }
    e.putInt(key+"Count",today(c,key)+1).apply();
  }

  static JSONObject status(Context c) throws JSONException {
    SharedPreferences p=prefs(c);
    Settings s=settings(c);
    if(enabled(c,"web") && s.adult && !listReady() && !failed) load(c);
    JSONObject json=new JSONObject();
    for(String key:KEYS) json.put(key,enabled(c,key)).put(key+"Count",today(c,key));
    return json.put("banner",s.banner).put("temporary",s.temporary).put("minutes",s.minutes)
        .put("cooldown",s.cooldown).put("message",s.message).put("mode",s.mode)
        .put("start",s.start).put("end",s.end).put("adult",s.adult).put("safe",s.safe)
        .put("keywords",p.getString("keywords","")).put("keywordEnabled",p.getBoolean("keywordEnabled",true))
        .put("partialKeywords",p.getBoolean("partialKeywords",false))
        .put("allow",p.getString("allow","")).put("deny",p.getString("deny",""))
        .put("active",active(c)).put("total",total(c)).put("domains",list.size())
        .put("failed",failed).put("cooldownLeft",(cooldown(c)+59999)/60000)
        .put("accessLeft",(remainingAccess()+59999)/60000);
  }
  static void save(Context c,JSONObject json) throws JSONException {
    SharedPreferences.Editor edit=prefs(c).edit();
    for(String key:KEYS) edit.putBoolean(key,json.optBoolean(key,false));
    String mode=json.optString("mode","always");
    String start=json.optString("start","22:00"),end=json.optString("end","07:00");
    if (!Arrays.asList("always","focus","schedule").contains(mode) ||
        !start.matches("([01]\\d|2[0-3]):[0-5]\\d") || !end.matches("([01]\\d|2[0-3]):[0-5]\\d") ||
        (mode.equals("schedule")&&start.equals(end))) throw new IllegalArgumentException("schedule");
    String allow=json.optString("allow",""),deny=json.optString("deny","");
    new DomainRules(allow,deny);
    // Partial or older clients must not clear the list when updating other controls.
    SharedPreferences current=prefs(c);
    String keywords=json.optString("keywords",current.getString("keywords",""));
    boolean partial=json.optBoolean("partialKeywords",current.getBoolean("partialKeywords",false));
    new KeywordRules(keywords,partial);
    edit.putString("keywords",keywords).putBoolean("partialKeywords",partial)
        .putBoolean("keywordEnabled",json.optBoolean("keywordEnabled",current.getBoolean("keywordEnabled",true)));
    int mins=json.optInt("minutes",5),cooldown=json.optInt("cooldown",30);
    String message=json.optString("message",MOTTO).trim();
    if (mins<1 || mins>30 || cooldown<1 || cooldown>1440 || message.length()>140)
      throw new IllegalArgumentException("options");
    edit.putBoolean("adult",json.optBoolean("adult",true)).putBoolean("safe",json.optBoolean("safe",false))
        .putBoolean("temporary",json.optBoolean("temporary",false)).putBoolean("banner",json.getBoolean("banner"))
        .putInt("minutes",mins).putInt("cooldown",cooldown).putString("mode",mode).putString("start",start)
        .putString("end",end).putString("allow",allow).putString("deny",deny).putString("message",message).apply();
    grant=null;
    until=0;
    clock.removeCallbacks(expire);
    cached=null;
    if (enabled(c,"web") && settings(c).adult) load(c);
  }
}
