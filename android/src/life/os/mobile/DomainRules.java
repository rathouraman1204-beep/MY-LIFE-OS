package life.os.mobile;

import java.net.IDN;
import java.net.URI;
import java.util.*;
import java.io.*;

/** Local host policy. Never log or return full addresses to the UI. */
final class DomainRules {
  private final Set<String> allow, deny;
  DomainRules(String allow, String deny) {
    this.allow = parse(allow);
    this.deny = parse(deny);
  }

  static String normalize(String raw) {
    if (raw == null || raw.length() > 254) return null;
    try {
      String host = IDN.toASCII(raw, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
      if (host.endsWith(".")) host = host.substring(0,host.length()-1);
      if (host.length()>253 || host.indexOf('.')<=0 || host.endsWith(".") || host.contains("..")) return null;
      return host;
    } catch (IllegalArgumentException invalid) { return null; }
  }

  private static Set<String> parse(String text) {
    if (text.length() > 16000) throw new IllegalArgumentException("List too long");
    Set<String> domains = new HashSet<>();
    for (String entry : text.split("[,\\s]+")) {
      if (entry.isEmpty()) continue;
      String domain = normalize(entry);
      if (domain == null || domain.matches("[0-9.]+") || domains.size()>=200)
        throw new IllegalArgumentException("Invalid domain");
      domains.add(domain);
    }
    return domains;
  }

  static Set<String> load(InputStream input) throws IOException {
    Set<String> domains = new HashSet<>();
    try (BufferedReader reader = new BufferedReader(new InputStreamReader(input,"UTF-8"))) {
      for (String line; (line=reader.readLine())!=null;) {
        if (line.startsWith("*.")) domains.add(line.substring(2));
      }
    }
    if (domains.isEmpty()) throw new IOException("No domains");
    return domains;
  }

  static boolean matches(String host, Set<String> domains) {
    if (domains.isEmpty()) return false;
    while (host.indexOf('.')>0) {
      if (domains.contains(host)) return true;
      host = host.substring(host.indexOf('.')+1);
    }
    return false;
  }

  static final class Address {
    final String host;
    final boolean unsafeSearch, keyword;
    Address(String host, boolean unsafeSearch, boolean keyword) {
      this.keyword=keyword;
      this.host = host;
      this.unsafeSearch = unsafeSearch;
    }
  }

  // Formatted omnibox text can contain directional markers or a non-URI display
  // path. Validate the authority independently. Never guess a domain from a title.
  static Address display(CharSequence text,boolean strictSearch) {
    return display(text,strictSearch,KeywordRules.NONE);
  }
  static Address display(CharSequence text,boolean strictSearch,KeywordRules keywords) {
    if(text==null || text.length()==0) return null;
    int n=Math.min(text.length(),8192);
    String raw=text.subSequence(0,n).toString().trim()
        .replace("\u200e","").replace("\u200f","")
        .replace("\u2066","").replace("\u2067","").replace("\u2068","").replace("\u2069","");
    int start=raw.regionMatches(true,0,"https://",0,8)?8:raw.regionMatches(true,0,"http://",0,7)?7:0;
    int end=start;
    while(end<raw.length() && "/?#".indexOf(raw.charAt(end))<0) end++;
    if(end==raw.length() && text.length()>n) return null;
    String authority=raw.substring(start,end);
    if(authority.indexOf('@')>=0 || authority.indexOf(' ')>=0) return null;
    Address host=address(authority);
    if(host==null) return null;
    Address search=strictSearch?address(raw):null;
    boolean unsafe=search!=null && search.host.equals(host.host) && search.unsafeSearch;
    return new Address(host.host,unsafe,keywords.matches(host.host,raw));
  }

  // Inspect only the committed address bar. Drop the path, port, fragment and search terms.
  static Address address(String raw) { return address(raw,KeywordRules.NONE); }
  static Address address(String raw,KeywordRules keywords) {
    if (raw==null || raw.length()>8192) return null;
    String url = raw.trim();
    if (!url.regionMatches(true,0,"https://",0,8) && !url.regionMatches(true,0,"http://",0,7)) url="https://"+url;
    try {
      URI uri = new URI(url.replace(" ","%20"));
      String host=uri.getHost();
      if (host==null && uri.getRawAuthority()!=null && uri.getRawUserInfo()==null)
        host=uri.getRawAuthority().replaceFirst(":[0-9]+$","");
      host=normalize(host);
      if (host==null) return null;
      String path=uri.getPath();
      String query=uri.getRawQuery();
      boolean unsafe=false;
      if (query!=null) {
        if (host.matches("(www\\.)?google\\.(com|co\\.in|co\\.uk|[a-z]{2})") && "/search".equals(path))
          unsafe=!strict(query,"safe","active");
        if ((host.equals("bing.com") || host.equals("www.bing.com")) && "/search".equals(path))
          unsafe=!strict(query,"adlt","strict");
        if ((host.equals("duckduckgo.com") || host.equals("www.duckduckgo.com"))
            && query.matches("(?i)(.*&)?q=.*")) unsafe=!strict(query,"kp","1");
      }
      return new Address(host,unsafe,keywords.matches(host,url));
    } catch (Exception invalid) { return null; }
  }

  private static boolean strict(String query, String name, String value) {
    boolean found=false;
    for (String param : query.split("&")) {
      if (param.regionMatches(true,0,name+"=",0,name.length()+1)) {
        if (!param.equalsIgnoreCase(name+"="+value)) return false;
        found=true;
      }
    }
    return found;
  }

  String reason(Address address, Set<String> adult, boolean safe) {
    if (address==null || matches(address.host,allow)) return null;
    if (matches(address.host,deny)) return "On your blocklist";
    if (matches(address.host,adult)) return "Adult website filter";
    if (address.keyword) return "Blocked keyword";
    return safe && address.unsafeSearch ? "Strict SafeSearch required" : null;
  }
}
