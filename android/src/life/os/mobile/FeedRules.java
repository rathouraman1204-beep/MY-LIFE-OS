package life.os.mobile;

/** Only match known viewer controls, never an inline video or a feed thumbnail. */
final class FeedRules {
  static final String INSTAGRAM = "com.instagram.android";
  static final String YOUTUBE = "com.google.android.youtube";
  static final int NONE = 0, VIEWER = 1, PLAYER = 2, ACTION = 4;

  static String key(CharSequence pkg) {
    if (pkg == null) return null;
    if (INSTAGRAM.contentEquals(pkg)) return "reels";
    if (YOUTUBE.contentEquals(pkg)) return "shorts";
    return null;
  }

  static int signal(String pkg, String resource, boolean selected, boolean large) {
    if (resource == null || !resource.startsWith(pkg + ":id/")) return NONE;
    String id = resource.substring(pkg.length() + 4);
    if (INSTAGRAM.equals(pkg)) {
      switch (id) {
        case "clips_tab":
        case "reels_tab":
          return selected ? VIEWER : NONE;
        case "clips_viewer_view_pager":
        case "clips_viewer_viewpager":
        case "clips_viewer_root":
        case "clips_viewer_container":
        case "clips_viewer_recycler_view":
        case "clips_viewer_video_layout":
          return large ? VIEWER : NONE;
        case "clips_video_container":
        case "clips_video_layout":
          return large ? PLAYER : NONE;
        case "clips_viewer_like_button":
        case "clips_viewer_comment_button":
        case "clips_viewer_more_button":
        case "clips_viewer_action_bar":
          return ACTION;
      }
    } else if (YOUTUBE.equals(pkg)) {
      switch (id) {
        case "reel_watch_fragment_root":
        case "reel_watch_player":
        case "reel_player_page_container":
        case "reel_watch_sequence_view_pager":
        case "shorts_player":
          return large ? VIEWER : NONE;
        case "reel_player_overlay":
        case "reel_player_underlay":
          return large ? PLAYER : NONE;
        case "reel_like_button":
        case "reel_comment_button":
        case "reel_action_bar":
          return ACTION;
      }
    }
    return NONE;
  }

  static boolean matches(int signals) {
    return (signals & VIEWER) != 0 || (signals & (PLAYER | ACTION)) == (PLAYER | ACTION);
  }
}
