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
    System.out.println("Domain rules OK. Bundled entries "+bundled.size());
  }
}
