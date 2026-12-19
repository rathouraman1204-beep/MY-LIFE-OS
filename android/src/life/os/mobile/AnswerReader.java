package life.os.mobile;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.widget.Toast;
import java.util.Locale;

/** Speak voice replies and requested text only with an installed, offline Android voice. */
final class AnswerReader {
  private final Activity host;
  private final Runnable onEnd;
  private final Handler main = new Handler(Looper.getMainLooper());
  private TextToSpeech engine;
  private int generation;
  private String pending;
  private boolean ready;

  AnswerReader(Activity host, Runnable onEnd) {
    this.host = host;
    this.onEnd = onEnd;
  }

  boolean read(String requested) {
    if (requested == null || requested.trim().isEmpty() || locked()) return false;
    stop();
    pending = requested.substring(0,Math.min(requested.length(),TextToSpeech.getMaxSpeechInputLength()));
    if (engine == null) {
      engine = new TextToSpeech(host, status -> main.post(() -> {
        if (engine == null) return;
        ready = status == TextToSpeech.SUCCESS;
        if (!ready) { unavailable(); release(); return; }
        engine.setOnUtteranceProgressListener(new UtteranceProgressListener() {
          @Override public void onStart(String id) {}
          @Override public void onDone(String id) { ended(id,false); }
          @Override public void onError(String id) { ended(id,true); }
        });
        speakPending();
      }));
    } else if (ready) speakPending();
    return true;
  }

  private boolean locked() { return host.getSystemService(KeyguardManager.class).isDeviceLocked(); }
  private void ended(String id, boolean error) {
    main.post(() -> {
      if (!String.valueOf(generation).equals(id)) return;
      if (error) unavailable(); else onEnd.run();
    });
  }

  private void speakPending() {
    String line = pending;
    pending = null;
    if (line == null || locked()) { onEnd.run(); return; }
    Locale language = new Locale(line.matches("(?s).*[\u0900-\u097F].*")?"hi":"en", "IN");
    // Many Android engines default to a network voice even with local voices installed.
    engine.setLanguage(language);
    Voice voice=engine.getVoice();
    if (!usable(voice,language)) {
      Voice best=null;
      java.util.Set<Voice> voices=engine.getVoices();
      if (voices!=null) for (Voice item:voices) {
        if (!usable(item,language)) continue;
        if (best==null || item.getLocale().equals(language)) best=item;
      }
      if (best==null || engine.setVoice(best)!=TextToSpeech.SUCCESS) { unavailable(); return; }
    }
    engine.setAudioAttributes(new android.media.AudioAttributes.Builder()
        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
    if (
        engine.speak(line, TextToSpeech.QUEUE_FLUSH, null, String.valueOf(generation)) == TextToSpeech.ERROR)
      unavailable();
  }

  private boolean usable(Voice voice,Locale language) {
    return voice!=null && !voice.isNetworkConnectionRequired()
        && voice.getLocale().getLanguage().equals(language.getLanguage())
        && (voice.getFeatures()==null || !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED));
  }

  private void unavailable() {
    Toast.makeText(host,"Install an offline Android voice to read this answer.", Toast.LENGTH_SHORT).show();
    onEnd.run();
  }

  void stop() {
    pending=null;
    generation++;
    if (engine!=null && ready) engine.stop();
  }

  void release() {
    stop();
    if (engine!=null) engine.shutdown();
    ready=false;
    engine=null;
  }
}
