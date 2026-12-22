package life.os.mobile;

import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import org.json.JSONObject;

/** One native surface for the accessibility window, in-app preview and local browser. */
final class ProtectionPanel extends FrameLayout {
  final boolean iron, light, animate;
  final int ink, muted, accent, base, line;
  final LinearLayout card;
  final TextView remaining;
  private final Runnable close;
  private final Runnable tick=this::updateTimer;
  private boolean closing;
  private final View emblem;

  static void appearance(Context c, JSONObject value) {
    Protection.prefs(c).edit().putString("theme",value.optString("theme","system"))
        .putBoolean("iron",value.optBoolean("iron")).putBoolean("reduce",value.optBoolean("reduce")).apply();
  }

  static void focus(Context c) {
    c.startActivity(new Intent(c, MainActivity.class).setAction(Timers.ACTION+"open")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra("route","/growth/timer"));
  }

  static void preview(Activity activity) {
    Dialog dialog=new Dialog(activity,android.R.style.Theme_Material_NoActionBar_TranslucentDecor);
    ProtectionPanel panel=new ProtectionPanel(activity,Protection.app("reels"),true,dialog::dismiss);
    dialog.setContentView(panel);
    Window window=dialog.getWindow();
    window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    window.setLayout(-1,-1);
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.show();
  }

  ProtectionPanel(Context c,Protection.Hit hit,boolean preview,Runnable close) {
    super(c);
    this.close=close;
    SharedPreferences p=Protection.prefs(c);
    Protection.Settings options=Protection.settings(c);
    String theme=p.getString("theme","system");
    light="light".equals(theme)||("system".equals(theme) &&
        (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)!=Configuration.UI_MODE_NIGHT_YES);
    iron=p.getBoolean("iron",false);
    animate=ValueAnimator.areAnimatorsEnabled()&&!p.getBoolean("reduce",false);
    base=light?(iron?0xfffffaf0:0xfffafaff):(iron?0xff180f11:0xff111326);
    ink=light?0xff151728:0xfffaf9ff;
    muted=light?0xff57586c:0xffb9bacd;
    accent=light?(iron?0xff9d350c:0xff4840bb):(iron?0xffffba62:0xffa5a4ff);
    line=light?0x22181832:0x28ffffff;
    setBackgroundColor(0xb3050713);
    setClickable(true);
    setFitsSystemWindows(true);
    setPadding(dp(14),dp(18),dp(14),dp(18));
    ScrollView scroll=new ScrollView(c);
    scroll.setVerticalScrollBarEnabled(false);
    addView(scroll,new LayoutParams(-1,-2, Gravity.CENTER));
    card=new LinearLayout(c);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setGravity(Gravity.CENTER_HORIZONTAL);
    card.setPadding(dp(20),dp(14),dp(20),dp(20));
    GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
        new int[]{light?(iron?0xffffe8cc:0xffe4e4ff):(iron?0xff3c1717:0xff25254d),base,base});
    bg.setCornerRadius(dp(iron?18:32));
    bg.setStroke(dp(1),line);
    card.setBackground(bg);
    scroll.addView(card,new ScrollView.LayoutParams(-1,-2));

    LinearLayout top=row();
    TextView state=label(preview?"PREVIEW":(iron?"ARC  /  PROTECTION":"PROTECTION ON"),11,accent,true);
    state.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
    state.setLetterSpacing(.12f);
    top.addView(state,new LinearLayout.LayoutParams(0,-2,1));
    TextView x=label("×",26,ink,false);
    x.setContentDescription("Close");
    x.setOnClickListener(v->finish(null));
    top.addView(x,dp(48),dp(48));
    add(top,0);
    emblem=new Mark(c);
    card.addView(emblem,dp(100),dp(100));
    TextView name=label(hit.name,25,ink,true);
    name.setLetterSpacing(-.03f);
    name.setMaxLines(3);
    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
    add(name,10);
    add(label(hit.reason,15,muted,false),4);
    LinearLayout stats=row();
    stats.setBackground(shape(light?0x0a101330:0x0affffff,iron?10:19));
    stats.setPadding(dp(4),dp(13),dp(4),dp(13));
    stat(stats,Integer.toString(Protection.total(c)),"Blocked today");
    View divider=new View(c);
    divider.setBackgroundColor(line);
    stats.addView(divider,dp(1),dp(32));
    stat(stats,options.mode.equals("focus")?"Focus":options.mode.equals("schedule")?"Scheduled":"Always","Mode");
    add(stats,20);
    remaining=label("",14,accent,true);
    add(remaining,10);
    updateTimer();
    if (!options.message.isEmpty()) {
      TextView quote=label(options.message,15,muted,false);
      quote.setLineSpacing(dp(2),1);
      add(quote,15);
    }
    action("Return to Focus", true, v->finish(preview?null:()->focus(c)));
    if (options.temporary) {
      long wait=Protection.cooldown(c);
      if (wait>0) add(label("Access available in "+((wait+59999)/60000)+" min",13,muted,false),14);
      else action("Allow for "+options.minutes+" min", false, v->{
        if (!preview && Protection.grant(c,hit)) {
          Toast.makeText(c,"Access granted. Reopen to continue.",Toast.LENGTH_SHORT).show();
        }
        finish(null);
      });
    }
    if (preview) add(label("Preview only · Buttons close this screen",12,muted,false),10);
  }

  private int dp(float d) { return Math.round(d*getResources().getDisplayMetrics().density); }
  private GradientDrawable shape(int fill,int radius) {
    GradientDrawable s=new GradientDrawable();
    s.setColor(fill);
    s.setCornerRadius(dp(radius));
    s.setStroke(dp(1),line);
    return s;
  }
  private TextView label(String text,int size,int color,boolean bold) {
    TextView t=new TextView(getContext());
    t.setText(text);
    t.setGravity(Gravity.CENTER);
    t.setTextColor(color);
    t.setTextSize(size);
    t.setIncludeFontPadding(false);
    t.setTypeface(Typeface.create(iron && size<13?"monospace":"sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
    return t;
  }
  private LinearLayout row() {
    LinearLayout l=new LinearLayout(getContext());
    l.setGravity(Gravity.CENTER);
    l.setOrientation(LinearLayout.HORIZONTAL);
    return l;
  }
  private void add(View v,int margin) {
    LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
    params.topMargin=dp(margin);
    card.addView(v,params);
  }
  private void stat(LinearLayout row,String value,String caption) {
    LinearLayout l=new LinearLayout(getContext());
    l.setOrientation(LinearLayout.VERTICAL);
    l.setGravity(Gravity.CENTER);
    l.addView(label(value,17,ink,true));
    TextView text=label(caption,12,muted,false);
    text.setPadding(0,dp(4),0,0);
    l.addView(text);
    row.addView(l,new LinearLayout.LayoutParams(0,-2,1));
  }
  private void action(String text,boolean primary,OnClickListener listener) {
    TextView button=label(text,15,primary?base:ink,true);
    button.setFocusable(true);
    button.setMinHeight(dp(50));
    button.setPadding(dp(8),dp(10),dp(8),dp(10));
    button.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x40595980),
        shape(primary?accent:Color.TRANSPARENT,iron?10:26),null));
    button.setOnClickListener(listener);
    add(button,primary?20:9);
  }
  void dismiss() { finish(null); }
  private void finish(Runnable after) {
    if (closing) return;
    closing=true;
    Runnable done=()->{close.run(); if (after!=null) after.run();};
    if (!animate || !isAttachedToWindow()) done.run();
    else card.animate().alpha(0).translationY(dp(12)).setDuration(145).withEndAction(done).start();
  }
  private void updateTimer() {
    TimerClock timer=Protection.focus(getContext());
    boolean visible=timer!=null && timer.timed;
    remaining.setVisibility(visible?VISIBLE:GONE);
    if (visible) {
      remaining.setText(timer.formatted()+" left in Focus");
      if (isAttachedToWindow()) postDelayed(tick,1000);
    }
  }
  @Override protected void onMeasure(int w,int h) {
    getChildAt(0).getLayoutParams().width=Math.min(dp(418),Math.max(1,MeasureSpec.getSize(w)-getPaddingLeft()-getPaddingRight()));
    super.onMeasure(w,h);
  }
  @Override protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    updateTimer();
    if (!animate) return;
    card.setAlpha(0);
    card.setTranslationY(dp(18));
    card.animate().alpha(1).translationY(0).setInterpolator(new DecelerateInterpolator()).setDuration(235).start();
    emblem.animate().scaleX(1.055f).scaleY(1.055f).setDuration(650)
        .withEndAction(()->emblem.animate().scaleX(1).scaleY(1).setDuration(800).start()).start();
  }
  @Override protected void onDetachedFromWindow() {
    removeCallbacks(tick);
    card.animate().cancel();
    emblem.animate().cancel();
    super.onDetachedFromWindow();
  }

  private final class Mark extends View {
    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF rect=new RectF(-43,-43,43,43);
    final Path shield=new Path();
    Mark(Context context) {
      super(context);
      shield.moveTo(0,-22);shield.lineTo(18,-15);shield.lineTo(18,-2);
      shield.quadTo(18,13,0,23);shield.quadTo(-18,13,-18,-2);shield.lineTo(-18,-15);shield.close();
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeCap(Paint.Cap.ROUND);
      paint.setStrokeJoin(Paint.Join.ROUND);
    }
    @Override protected void onDraw(Canvas canvas) {
      canvas.translate(getWidth()/2f,getHeight()/2f);
      canvas.scale(getWidth()/100f,getHeight()/100f);
      paint.setColor(accent);
      paint.setAlpha(50);
      paint.setStrokeWidth(1);
      canvas.drawCircle(0,0,48,paint);
      canvas.drawCircle(0,0,34,paint);
      paint.setAlpha(210);
      paint.setStrokeWidth(iron?5:2);
      for (int i=0;i<(iron?12:3);i++) canvas.drawArc(rect,i*(iron?30:120)-82,iron?20:94,false,paint);
      paint.setColor(iron?(light?0xff057288:0xff75ecff):accent);
      paint.setStrokeWidth(3);
      if (iron) {
        canvas.drawCircle(0,0,26,paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(0,0,16,paint);
      } else {
        canvas.drawPath(shield,paint);
        canvas.drawLine(-8,0,-2,6,paint);
        canvas.drawLine(-2,6,9,-6,paint);
      }
      paint.setStyle(Paint.Style.STROKE);
    }
  }
}
