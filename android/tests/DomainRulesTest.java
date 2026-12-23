package life.os.mobile;

import java.io.*;
import java.util.*;
public class DomainRulesTest {
  public static void main(String[] args) throws Exception {
    Set<String> bundled=DomainRules.load(new FileInputStream("android/res/raw/oisd_nsfw_small.txt"));
    assert bundled.size()>=17000;
    assert DomainRules.matches("www.pornhub.com",bundled);
    Set<String> list=Collections.singleton("example.com");
    DomainRules rules=new DomainRules("health.example.com","blocked.test");
    assert rules.reason(DomainRules.address("https://sub.health.example.com/path"),list,false)==null;
    assert rules.reason(DomainRules.address("https://example.com.attacker.test/path"),list,false)==null;
    assert rules.reason(DomainRules.address("https://myexample.com"),list,false)==null;
    assert rules.reason(DomainRules.address("https://good.test@EXAMPLE.com.:443/path?ok=yes"),list,false)!=null;
    assert rules.reason(DomainRules.address("a.blocked.test"),list,false)!=null;
    assert "xn--bcher-kva.example".equals(DomainRules.normalize("Bücher.example"));
    assert rules.reason(DomainRules.address("https://www.google.co.in/search?q=hello"),list,true)!=null;
    assert rules.reason(DomainRules.address("https://www.google.com/search?q=hello&safe=active"),list,true)==null;
    assert rules.reason(DomainRules.address("https://bing.com/search?adlt=strict&adlt=off"),list,true)!=null;
    assert rules.reason(DomainRules.address("https://duckduckgo.com/?q=birds&kp=1"),list,true)==null;
    assert DomainRules.address("file:///secret")==null;
    assert DomainRules.address("not a url")==null;
    assert DomainRules.display("\u2066HTTPS://WWW.Example.COM.:443/a[b?q=hello world\u2069",false).host.equals("www.example.com");
    assert DomainRules.display("https://example.com.evil.test/x",false).host.equals("example.com.evil.test");
    assert DomainRules.display("https://example.com/hello%unescaped",false).host.equals("example.com");
    assert DomainRules.display("not a website",false)==null;
    assert DomainRules.display("https://www.google.com/search?q=birds",true).unsafeSearch;
    assert !DomainRules.display("https://www.google.com/search?q=birds&safe=active",true).unsafeSearch;
    assert DomainRules.display("chrome://newtab",false)==null;
    assert DomainRules.display("example.org - result",false)==null;
    KeywordRules terms=new KeywordRules("free games\nreel\nपढ़ाई\nbücher",false);
    for(String url:new String[]{"https://reel.example.com","https://example.com/FREE-games/video",
        "https://example.com/free%20games","https://example.com/?q=Free+games+today",
        "https://example.com/?%71=free%20games","https://www.youtube.com/results?search_query=reel",
        "https://search.yahoo.com/search?p=free+games","https://safe.duckduckgo.com/html/?kp=1&q=free%20games",
        "https://example.com/?query=ＦＲＥＥ%20games","https://example.com/?q=पढ़ाई",
        "https://example.com/?q=re\u200Bel","https://xn--bcher-kva.example"}) {
      assert DomainRules.display(url,false,terms).keyword:url;
      assert DomainRules.address(url,terms).keyword:url;
    }
    for(String url:new String[]{"https://reels.example.com","https://example.com/?q=free+board+games",
        "https://example.com/?token=reel","https://example.com/?q=free&other=games",
        "https://example.com/#token=reel","https://example.com/?q=freelance"}) {
      assert !DomainRules.display(url,false,terms).keyword:url;
      assert !DomainRules.address(url,terms).keyword:url;
    }
    assert DomainRules.display("example.com/free games/%bad%",false,terms).keyword;
    assert DomainRules.display("reels.example.com",false,new KeywordRules("reel",true)).keyword;
    assert !DomainRules.display("example.com/reel",false).keyword;
    assert rules.reason(DomainRules.address("health.example.com/reel",terms),list,true)==null;
    assert "Blocked keyword".equals(rules.reason(DomainRules.address("study.test/reel",terms),list,true));
    assert "On your blocklist".equals(rules.reason(DomainRules.address("blocked.test/reel",terms),list,true));
    assert DomainRules.display("https://www.google.com/search?q=reel",true,terms).unsafeSearch;
    StringBuilder tooMany=new StringBuilder();
    for(int i=0;i<101;i++) tooMany.append("game").append(i).append('\n');
    for(String invalid:new String[]{"!!!","GAMES\ngames",tooMany.toString(),String.join("",Collections.nCopies(65,"a"))}) {
      try {new KeywordRules(invalid,false); throw new AssertionError("invalid rule accepted");}
      catch(IllegalArgumentException expected) {}
    }
    System.out.println("Domain rules OK. Bundled entries "+bundled.size());
  }
}
