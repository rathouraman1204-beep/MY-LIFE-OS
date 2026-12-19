package life.os.mobile;

import android.content.Context;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.util.*;

final class AppAssets {
  static WebResourceResponse serve(Context host, WebResourceRequest r, String page) {
    String path = r.getUrl().getPath();
    if (path == null || path.isEmpty() || path.contains("..")) return missing();
    String asset = r.isForMainFrame() ? page : path.substring(1);
    String mime =
        android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(asset.substring(asset.lastIndexOf('.') + 1));
    if (asset.endsWith(".js")) mime = "application/javascript";
    if (asset.endsWith(".woff2")) mime = "font/woff2";
    try {
      InputStream stream = host.getAssets().open(asset);
      Map<String, String> headers = new HashMap<>();
      headers.put(
          "Content-Security-Policy",
          "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src"
              + " 'self' data: blob:; connect-src 'self' https: wss:; frame-src 'none';"
              + " object-src 'none'; base-uri 'none'; form-action 'none'");
      return new WebResourceResponse(
          mime == null ? "application/octet-stream" : mime,
          null,
          200,
          "OK",
          headers,
          stream);
    } catch (IOException e) {
      return missing();
    }
  }

  static WebResourceResponse missing() {
    return new WebResourceResponse(
        "text/plain",
        "UTF-8",
        404,
        "Not found",
        Collections.emptyMap(),
        new ByteArrayInputStream(new byte[0]));
  }
}
