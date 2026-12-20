package life.os.mobile;

import android.Manifest;
import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.speech.*;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;

/** Visible, foreground-only entry point. Never read intent extras, screen contents or caller data. */
public final class AssistActivity extends Activity {
  static final String EDIT = "life.os.mobile.expense.";
  private LinearLayout panel, actions;
  private Button addExpense;
  private String preset;
  private boolean light;
  private EditText draft;
  private TextView status, privacy;
  private FrameLayout root;
  private PanelExpense expense;
  private ExpenseEditor editor;
  private TextView title;
  private AnswerReader reader;
  private final Runnable dismissReceipt = () -> finish();
  private final Runnable panelTimeout = () -> showResult("timeout","","");
  private Button mic, language, submit;
  private SpeechRecognizer recognizer;
  private boolean hindi, granted;
  private View orb;
  private android.animation.ObjectAnimator pulse;
  private CheckBox handsFree;
  private boolean handingOff;
  private static final int AUDIO = 17;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable timeout = () -> stop("Timed out. Tap Speak to try again.");

  private boolean locked() {
    return getSystemService(KeyguardManager.class).isDeviceLocked();
  }

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    if (locked()) { finish(); return; }
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    hindi = getSharedPreferences("assistant", MODE_PRIVATE).getBoolean("hindi",false);
    light = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
        == android.content.res.Configuration.UI_MODE_NIGHT_NO;
    if (light) setTheme(R.style.JarvisLightPanel);
    root = new FrameLayout(this);
    reader = new AnswerReader(this, () -> {});
    root.setOnClickListener(v -> finish());
    new WindowFit(this, root);
    ScrollView scroll = new ScrollView(this);
    scroll.setClickable(true);
    scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
    GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
        light ? new int[]{0xffedf4ff,0xfff9f8ff,0xfff2efff}
              : new int[]{0xff272b42,0xff181929,0xff261f34});
    surface.setCornerRadius(dp(30));
    surface.setStroke(dp(1),0x35ffffff);
    scroll.setBackground(surface);
    FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(
        Math.min(dp(490), getResources().getDisplayMetrics().widthPixels-dp(24)), -2,
        Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
    bounds.setMargins(0,dp(12),0,dp(14));
    root.addView(scroll,bounds);
    panel = new LinearLayout(this);
    panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(dp(19),dp(14),dp(19),dp(19));
    scroll.addView(panel);

    LinearLayout top = new LinearLayout(this);
    top.setGravity(Gravity.CENTER_VERTICAL);
    orb = new View(this);
    GradientDrawable pearl = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
        new int[]{0xfff8feff,0xff8bdfff,0xff9586fa,0xff442c8a,0xfff9a9ee});
    pearl.setGradientType(GradientDrawable.RADIAL_GRADIENT);
    pearl.setGradientCenter(.38f,.29f);
    pearl.setGradientRadius(dp(38));
    pearl.setShape(GradientDrawable.OVAL);
    pearl.setStroke(dp(1),0xaaffffff);
    orb.setBackground(pearl);
    top.addView(orb,dp(42),dp(42));
    title = label("JARVIS",15);
    title.setLetterSpacing(.12f);
    title.setPadding(dp(12),0,0,0);
    title.setTypeface(Typeface.DEFAULT_BOLD);
    top.addView(title,new LinearLayout.LayoutParams(0,-2,1));
    language = button(hindi ? "हिन्दी" : "EN • IN", false);
    language.setContentDescription("Switch English or Hindi recognition");
    language.setOnClickListener(v -> {
      hindi = !hindi;
      language.setText(hindi ? "हिन्दी" : "EN • IN");
      getSharedPreferences("assistant",MODE_PRIVATE).edit().putBoolean("hindi",hindi).apply();
    });
    top.addView(language);
    Button close = button("×",false);
    close.setContentDescription("Close Jarvis");
    close.setTextSize(22);
    close.setOnClickListener(v -> finish());
    top.addView(close);
    panel.addView(top);
    status = label("Tap Speak or type a request.",15);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    status.setPadding(0,dp(14),0,dp(12));
    panel.addView(status);
    draft = new EditText(this);
    draft.setSaveEnabled(false);
    draft.setMinLines(1);
    draft.setMaxLines(4);
    draft.setTextSize(17);
    draft.setGravity(Gravity.TOP|Gravity.START);
    draft.setHint("Add ₹150 for petrol");
    draft.setHintTextColor(light?0xff645f80:0xffabaac2);
    draft.setTextColor(light?0xff211e3f:Color.WHITE);
    draft.setBackground(pill(light?0x1046359c:0x16ffffff,18));
    draft.setPadding(dp(15),dp(13),dp(15),dp(13));
    draft.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    draft.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    draft.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1800)});
    panel.addView(draft);
    privacy = label("Your phone transcribes speech. Expenses save here with Undo. Questions go to Groq.",12);
    privacy.setTextColor(light?0xff585575:0xffc0bfd6);
    privacy.setPadding(0,dp(10),0,dp(17));
    panel.addView(privacy);
    actions = new LinearLayout(this);
    mic = button("Speak",false);
    mic.setBackground(pill(light?0xff534696:0x21ffffff,26));
    mic.setTextColor(Color.WHITE);
    mic.setCompoundDrawablesWithIntrinsicBounds(R.drawable.voice,0,0,0);
    mic.setCompoundDrawablePadding(dp(6));
    mic.setOnClickListener(v -> {
      if (recognizer != null) { stop("Listening stopped."); return; }
      if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},AUDIO);
      else listen();
    });
    actions.addView(mic,new LinearLayout.LayoutParams(0,dp(52),1));
    submit = button("Send  ↗",true);
    submit.setOnClickListener(v -> deliver(false));
    LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0,dp(52),1.22f);
    right.leftMargin=dp(10);
    actions.addView(submit,right);
    panel.addView(actions);
    addExpense = button("＋   Add expense",false);
    addExpense.setBackground(pill(light ? 0x1446359c : 0x1aada6ff,24));
    addExpense.setOnClickListener(v -> beginEditor("Other"));
    LinearLayout.LayoutParams shortcut = new LinearLayout.LayoutParams(-1,dp(48));
    shortcut.topMargin=dp(10);
    panel.addView(addExpense,shortcut);
    handsFree = new CheckBox(this);
    handsFree.setText("Listen and send on launch");
    handsFree.setTextColor(light?0xff48406e:0xffdde2ff);
    handsFree.setTextSize(13);
    handsFree.setMinHeight(dp(48));
    handsFree.setChecked(getSharedPreferences("assistant", MODE_PRIVATE).getBoolean("auto",true));
    handsFree.setOnCheckedChangeListener((v,on) ->
        getSharedPreferences("assistant",MODE_PRIVATE).edit().putBoolean("auto",on).apply());
    panel.addView(handsFree);
    setContentView(root);
    if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
      scroll.setAlpha(0f);
      scroll.setTranslationY(dp(38));
      scroll.animate().alpha(1f).translationY(0f).setDuration(300)
          .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
    }
    // Only system UI or this package can launch the activity. Never prompt again on launch.
    String action=getIntent().getAction();
    for (String item:new String[]{"Food","Petrol","Other"})
      if ((EDIT+item).equals(action)) preset=item;
    granted=preset==null && state==null && handsFree.isChecked() &&
        checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
  }

  private void beginEditor(String category) {
    if (handingOff || locked() || !hasWindowFocus()) return;
    if (recognizer!=null) stop("");
    handingOff=true;
    runPanel("panel:"+category,false);
  }

  private void deliver(boolean spoken) {
    if (handingOff || locked() || recognizer!=null || isFinishing() || !hasWindowFocus()) return;
    handingOff=true;
    String command = draft.getText().toString().trim();
    if (!command.matches("(?s).*[0-9०-९].*")) { openChat(command,spoken); return; }
    runPanel(command,spoken);
  }

  private void runPanel(String command,boolean spoken) {
    addExpense.setVisibility(View.GONE);
    getSystemService(android.view.inputmethod.InputMethodManager.class)
        .hideSoftInputFromWindow(draft.getWindowToken(),0);
    draft.setEnabled(false);
    mic.setEnabled(false);
    submit.setEnabled(false);
    language.setEnabled(false);
    handsFree.setEnabled(false);
    status.setText(command.startsWith("panel:") ? "Opening expense…" : "Checking request…");
    draft.setVisibility(View.GONE);
    privacy.setVisibility(View.GONE);
    actions.setVisibility(View.GONE);
    handsFree.setVisibility(View.GONE);
    language.setVisibility(View.GONE);
    expense=new PanelExpense();
    handler.postDelayed(panelTimeout,15000);
    try {
      expense.start(this,panel,command,(state,response)->{
        if ("chat".equals(state)) {
          handler.removeCallbacks(panelTimeout);
          if (hasWindowFocus()) openChat(command,spoken); else finish();
        } else if ("review".equals(state) || "invalid".equals(state)) {
          handler.removeCallbacks(panelTimeout);
          if (editor!=null) {
            editor.showError(response.optString("title"));
            return;
          }
          try {
            editor=new ExpenseEditor(this,light,response,entry -> {
              if (locked() || !hasWindowFocus() || isFinishing()) { finish(); return; }
              handler.postDelayed(panelTimeout,15000);
              expense.save(entry);
            });
            status.setVisibility(View.GONE);
            title.setLetterSpacing(0);
            title.setText("New expense");
            panel.addView(editor,LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT);
          } catch (org.json.JSONException invalid) { showResult("failed","",""); }
        } else showResult(state,response.optString("title"),response.optString("speech"));
      });
    } catch (RuntimeException unavailable) { showResult("failed","",""); }
  }

  private void openChat(String command, boolean spoken) {
    if (locked() || isFinishing() || !hasWindowFocus()) return;
    AssistantRequest.submit(command,SystemClock.elapsedRealtime(),spoken);
    startActivity(new Intent(this,MainActivity.class)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
    finish();
  }

  private void showResult(String state,String title,String speech) {
    handler.removeCallbacks(panelTimeout);
    handler.removeCallbacks(dismissReceipt);
    if (isFinishing() || isDestroyed() || locked()) { finish(); return; }
    draft.setVisibility(View.GONE);
    privacy.setVisibility(View.GONE);
    handsFree.setVisibility(View.GONE);
    language.setVisibility(View.GONE);
    if (editor!=null) {
      panel.removeView(editor);
      editor=null;
      this.title.setText("JARVIS");
      this.title.setLetterSpacing(.12f);
      status.setVisibility(View.VISIBLE);
    }
    getSystemService(android.view.inputmethod.InputMethodManager.class)
        .hideSoftInputFromWindow(root.getWindowToken(),0);
    actions.setVisibility(View.VISIBLE);
    status.setTextSize(20);
    status.setTypeface(Typeface.DEFAULT_BOLD);
    status.setPadding(0,dp(20),0,dp(20));
    submit.setText("Done");
    submit.setEnabled(true);
    submit.setOnClickListener(v -> finish());
    mic.setCompoundDrawables(null,null,null,null);
    mic.setVisibility(View.GONE);
    if ("saved".equals(state)) {
      status.setText(title);
      if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
        status.setAlpha(0f);
        status.animate().alpha(1f).setDuration(180).start();
      }
      mic.setVisibility(View.VISIBLE);
      mic.setEnabled(true);
      mic.setText("Undo");
      mic.setOnClickListener(v -> {
        handler.removeCallbacks(dismissReceipt);
        reader.stop();
        mic.setEnabled(false);
        submit.setEnabled(false);
        status.setText("Undoing…");
        handler.postDelayed(panelTimeout,15000);
        expense.undo();
      });
      if (hasWindowFocus()) reader.read(speech);
      if (!getSystemService(android.view.accessibility.AccessibilityManager.class).isTouchExplorationEnabled())
        handler.postDelayed(dismissReceipt,6500);
    } else if ("undone".equals(state)) {
      status.setText("Expense undone");
      handler.postDelayed(dismissReceipt,2000);
    } else if ("setup".equals(state)) {
      status.setText(title);
    } else if ("login".equals(state) || "failed".equals(state)) {
      status.setText("login".equals(state) ? "Sign in to Life OS to save expenses."
          : "Couldn’t save. Review in Life OS.");
      mic.setEnabled(true);
      mic.setVisibility(View.VISIBLE);
      mic.setText("Cancel");
      mic.setOnClickListener(v -> finish());
      submit.setText("Open Jarvis");
      submit.setOnClickListener(v -> openChat(draft.getText().toString().trim(),false));
    } else {
      if (expense!=null) expense.close();
      status.setText("Check Transactions before retrying.");
    }
  }

  private int dp(int n) { return Math.round(getResources().getDisplayMetrics().density*n); }
  private GradientDrawable pill(int color,int radius) {
    GradientDrawable shape=new GradientDrawable();
    shape.setCornerRadius(dp(radius));
    shape.setColor(color);
    return shape;
  }
  private TextView label(String s,int size) {
    TextView text = new TextView(this);
    text.setText(s); text.setTextSize(size); text.setTextColor(light?0xff211e3f:0xfff3f2ff);
    return text;
  }
  private Button button(String s,boolean primary) {
    Button b = new Button(this);
    b.setText(s); b.setAllCaps(false);
    b.setTextColor(light ? (primary?Color.WHITE:0xff43387a) : (primary?0xff201831:0xffe6e4ff));
    b.setBackground(pill(primary?(light?0xff5645bf:0xffdcd4ff):0,26));
    b.setTextSize(14);
    b.setMinWidth(dp(44)); b.setMinimumWidth(dp(44));
    b.setPadding(dp(8),0,dp(8),0);
    b.setFilterTouchesWhenObscured(true);
    return b;
  }

  @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
    super.onRequestPermissionsResult(request,permissions,results);
    if (request!=AUDIO) return;
    if (results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED)
      { granted=true; mic.post(this::afterPermission); }
    else status.setText("Microphone access is off. Type here or enable it in Android settings.");
  }

  @Override public void onWindowFocusChanged(boolean focused) {
    super.onWindowFocusChanged(focused);
    if (focused && preset!=null) {
      String selected=preset;
      preset=null;
      beginEditor(selected);
    } else if (focused) afterPermission();
    else if (recognizer!=null) stop("Listening stopped.");
  }
  private void afterPermission() {
    if (granted && hasWindowFocus()) { granted=false; listen(); }
  }

  private void listen() {
    if (locked() || isFinishing() || isDestroyed() || !hasWindowFocus() || recognizer!=null) return;
    if (!SpeechRecognizer.isRecognitionAvailable(this)) {
      status.setText("No speech service found. You can type instead."); return;
    }
    try {
      final SpeechRecognizer active = SpeechRecognizer.createSpeechRecognizer(this);
      recognizer = active;
      mic.setText("Stop"); submit.setEnabled(false); language.setEnabled(false);
      draft.setEnabled(false); handsFree.setEnabled(false);
      status.setText("Starting microphone…");
      active.setRecognitionListener(new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle b) {
          if (active!=recognizer) return;
          status.setText(hindi?"सुन रहा हूँ…":"Listening…");
          if (pulse==null && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            pulse=android.animation.ObjectAnimator.ofFloat(orb,View.ALPHA,1f,.46f,1f);
            pulse.setDuration(1200);
            pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            pulse.start();
          }
        }
        @Override public void onPartialResults(Bundle b) {
          String partial=first(b);
          if (active==recognizer && !partial.isEmpty()) status.setText(partial);
        }
        @Override public void onResults(Bundle b) {
          if (active!=recognizer) return;
          String result=first(b);
          stop(result.isEmpty()?"No speech detected. Try again.":"Check your words, then tap Send.");
          if (!result.isEmpty()) {
            float[] scores=b.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
            boolean uncertain=scores!=null && scores.length>0 && scores[0]>=0 && scores[0]<.60f;
            boolean auto=handsFree.isChecked() && draft.length()==0 && !uncertain && result.length()<=1800;
            if (draft.length()>0) draft.append(" ");
            draft.append(result);
            if (auto) deliver(true);
            else if (uncertain) status.setText("I’m unsure what I heard. Check the text first.");
          }
        }
        @Override public void onError(int code) {
          if (active==recognizer) stop(code==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
              ? "Allow microphone access or type here." : "Couldn’t hear that. Check the language or try typing.");
        }
        @Override public void onBeginningOfSpeech() {}
        @Override public void onRmsChanged(float level) {}
        @Override public void onBufferReceived(byte[] audio) {}
        @Override public void onEndOfSpeech() {}
        @Override public void onEvent(int type, Bundle b) {}
      });
      Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
          .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
          .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
          .putExtra(RecognizerIntent.EXTRA_LANGUAGE,hindi?"hi-IN":"en-IN");
      handler.postDelayed(timeout,25000);
      active.startListening(i);
    } catch (RuntimeException unavailable) { stop("Speech unavailable. Type your request instead."); }
  }

  private static String first(Bundle b) {
    ArrayList<String> rows=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
    return rows==null || rows.isEmpty() || rows.get(0)==null?"":rows.get(0).trim();
  }
  private void stop(String message) {
    handler.removeCallbacks(timeout);
    if (pulse!=null) { pulse.cancel(); pulse=null; orb.setAlpha(1f); }
    SpeechRecognizer old=recognizer;
    recognizer=null;
    if (old!=null) { old.cancel(); old.destroy(); }
    mic.setText("Speak"); language.setEnabled(true); submit.setEnabled(true); draft.setEnabled(true); handsFree.setEnabled(true);
    status.setText(message);
  }
  @Override protected void onPause() {
    if (recognizer!=null) stop("Listening stopped.");
    if (reader!=null) reader.stop();
    super.onPause();
  }
  @Override protected void onDestroy() {
    handler.removeCallbacksAndMessages(null);
    if (expense!=null) expense.close();
    if (reader!=null) reader.release();
    super.onDestroy();
  }
  @Override protected void onResume() {
    super.onResume();
    if (locked()) finish();
  }
}
