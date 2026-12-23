package life.os.mobile;

import java.io.UnsupportedEncodingException;
import java.net.IDN;
import java.net.URLDecoder;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Local literal matching only. No regex from users or retained navigation data. */
final class KeywordRules {
  private static final Pattern FORMAT=Pattern.compile("\\p{Cf}");
  private static final Pattern SEPARATORS=Pattern.compile("[^\\p{L}\\p{N}\\p{M}]+");
  private static final Pattern LETTER_OR_NUMBER=Pattern.compile("[\\p{L}\\p{N}]");
  private static final Set<String> SEARCH_KEYS=new HashSet<>(Arrays.asList(
      "q","query","search","search_query","search_term","searchquery","keyword","keywords","s","text","wd"));
  static final KeywordRules NONE=new KeywordRules("",false);
  private final Set<String> terms=new LinkedHashSet<>();
  private final boolean partial;

  KeywordRules(String list,boolean partial) {
    this.partial=partial;
    if(list.length()>6500) throw new IllegalArgumentException("Keyword list too long");
    for(String line:list.split("\n")) {
      String term=line.trim();
      if(term.isEmpty()) continue;
      String normalized=fold(term);
      if(term.length()>64 || !LETTER_OR_NUMBER.matcher(normalized).find() ||
          !terms.add(partial?normalized:" "+normalized+" ") || terms.size()>100)
        throw new IllegalArgumentException("Invalid keyword list");
    }
  }

  private static String fold(String value) {
    String text=Normalizer.normalize(value,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    return SEPARATORS.matcher(FORMAT.matcher(text).replaceAll("")).replaceAll(" ").trim();
  }

  private boolean contains(String value) {
    String normalized=" "+fold(value)+" ";
    for(String term:terms) if(normalized.contains(term)) return true;
    return false;
  }

  private static String decode(String text) {
    try { return URLDecoder.decode(text,"UTF-8"); }
    catch(IllegalArgumentException malformed) {return text;}
    catch(UnsupportedEncodingException impossible) {throw new AssertionError(impossible);}
  }

  // Ignore unrelated query parameters such as session and tracking tokens.
  // Use the displayed path even when the address is not a well-formed URI.
  boolean matches(String host,String raw) {
    if(terms.isEmpty()) return false;
    if(contains(host) || (host.contains("xn--") && contains(IDN.toUnicode(host)))) return true;
    int start=raw.regionMatches(true,0,"https://",0,8)?8:raw.regionMatches(true,0,"http://",0,7)?7:0;
    int fragment=raw.indexOf('#',start);
    int end=fragment<0?raw.length():fragment;
    int query=raw.indexOf('?',start);
    if(query<0 || query>end) query=end;
    int path=raw.indexOf('/',start);
    if(path>=0 && path<query && contains(decode(raw.substring(path,query)))) return true;
    if(query==end) return false;
    for(String field:raw.substring(query+1,end).split("&")) {
      int eq=field.indexOf('=');
      if(eq<=0 || eq>48) continue;
      String key=decode(field.substring(0,eq)).toLowerCase(Locale.ROOT);
      if((SEARCH_KEYS.contains(key) || (key.equals("p") && host.endsWith(".yahoo.com")))
          && contains(decode(field.substring(eq+1)))) return true;
    }
    return false;
  }
}
