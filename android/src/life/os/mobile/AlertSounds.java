package life.os.mobile;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.Settings;
import android.widget.Toast;
import java.io.*;
import org.json.*;

// Android owns each sound choice, including Silent, vibration and Do Not Disturb.
final class AlertSounds {
  private static final String[] keys = {"focus", "break", "reminders", "work", "home"};
  private static final String[] ids = {Timers.ALERTS, Timers.BREAKS, Timers.REMINDERS, Timers.WORK, Timers.HOME};
  private static final String[] labels = {"Focus complete", "Break complete", "Tasks and habits", "Work attendance", "Home tasks"};

  static void channels(NotificationManager nm) {
    for (int i = 0; i < ids.length; i++) {
      NotificationChannel ch = new NotificationChannel(ids[i], labels[i],
          i < 3 ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_DEFAULT);
      ch.setLockscreenVisibility(i < 2 ? Notification.VISIBILITY_PUBLIC : Notification.VISIBILITY_PRIVATE);
      ch.enableVibration(true);
      nm.createNotificationChannel(ch);
    }
  }

  static String describe(Context c) throws JSONException {
    NotificationManager nm = c.getSystemService(NotificationManager.class);
    JSONObject result = new JSONObject();
    for (int i = 0; i < ids.length; i++) {
      NotificationChannel ch = nm.getNotificationChannel(ids[i]);
      Uri sound = ch.getSound();
      String text = "Custom sound";
      if (ch.getImportance() == NotificationManager.IMPORTANCE_NONE) text = "Blocked";
      else if (ch.getImportance() < NotificationManager.IMPORTANCE_DEFAULT || sound == null) text = "Silent";
      else if (RingtoneManager.isDefault(sound)) text = "Phone default";
      result.put(keys[i], text);
    }
    return result.toString();
  }

  static String select(Activity a, String key, boolean test) {
    NotificationManager nm = a.getSystemService(NotificationManager.class);
    for (int i = 0; i < ids.length; i++) {
      if (!keys[i].equals(key)) continue;
      if (test) {
        if (!nm.areNotificationsEnabled() || nm.getNotificationChannel(ids[i]).getImportance()
            == NotificationManager.IMPORTANCE_NONE) return "denied";
        nm.notify(120 + i, new Notification.Builder(a, ids[i]).setSmallIcon(R.drawable.timer)
            .setContentTitle("Sound test · " + labels[i]).setContentText("Life OS notification preview")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setTimeoutAfter(8000).setAutoCancel(true).build());
      } else {
        try {
          a.startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
              .putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName())
              .putExtra(Settings.EXTRA_CHANNEL_ID, ids[i]));
        } catch (ActivityNotFoundException unsupported) {
          a.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
              .putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
        }
      }
      return "ok";
    }
    return "invalid";
  }

  // Explicit file selection only. Add one copy to Android's Notifications library.
  static void importFile(Activity a, Uri source) {
    if (Build.VERSION.SDK_INT < 29 || !"content".equals(source.getScheme())) return;
    Context c = a.getApplicationContext();
    new Thread(() -> {
      ContentResolver resolver = c.getContentResolver();
      Uri out = null;
      String result = "Choose a short MP3, WAV, OGG or M4A file up to 5 MB.";
      try {
        String mime = resolver.getType(source);
        String ext;
        if ("audio/mpeg".equals(mime)) ext = ".mp3";
        else if ("audio/wav".equals(mime) || "audio/x-wav".equals(mime)) ext = ".wav";
        else if ("audio/ogg".equals(mime)) ext = ".ogg";
        else if ("audio/mp4".equals(mime) || "audio/x-m4a".equals(mime)) ext = ".m4a";
        else throw new IOException();
        try (InputStream in = resolver.openInputStream(source)) {
          if (in == null) throw new IOException();
          String name = "Life OS " + android.text.format.DateFormat.format("MMM-dd HH-mm-ss",
              System.currentTimeMillis()) + ext;
          ContentValues v = new ContentValues();
          v.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
          v.put(MediaStore.Audio.Media.MIME_TYPE, mime);
          v.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_NOTIFICATIONS + "/Life OS");
          v.put(MediaStore.Audio.Media.IS_NOTIFICATION, 1);
          v.put(MediaStore.Audio.Media.IS_MUSIC, 0);
          v.put(MediaStore.Audio.Media.IS_PENDING, 1);
          out = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
          if (out == null) throw new IOException();
          try (OutputStream stream = resolver.openOutputStream(out)) {
            if (stream == null) throw new IOException();
            byte[] bytes = new byte[8192];
            int count = 0;
            for (int n; (n = in.read(bytes)) != -1;) {
              count += n;
              if (count > 5242880) throw new IOException();
              stream.write(bytes, 0, n);
            }
            if (count == 0) throw new IOException();
          }
          v.clear();
          v.put(MediaStore.Audio.Media.IS_PENDING, 0);
          if (resolver.update(out, v, null, null) != 1) throw new IOException();
          out = null;
          result = "Added " + name + ". Select it in the sound settings for an alert.";
        }
      } catch (IOException | RuntimeException ex) {
        if (out != null) try { resolver.delete(out, null, null); } catch (RuntimeException ignored) {}
      }
      final String message = result;
      a.runOnUiThread(() -> Toast.makeText(c, message, Toast.LENGTH_LONG).show());
    }, "LifeOS-audio-import").start();
  }
}
