package life.os.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.function.Consumer;
import org.json.*;

/** Compact native controls inside the assistant's existing scrollable sheet. */
final class ExpenseEditor extends LinearLayout {
  private final Activity host;
  private final int ink, muted, tint, accent, onAccent;
  private final EditText amount, note;
  private final TextView error;
  private final Button account, save;
  private final RadioGroup categories;
  private final String[] ids, names;
  private int selected = -1;
  private AlertDialog picker;

  ExpenseEditor(Activity host, boolean light, JSONObject draft, Consumer<JSONObject> submit)
      throws JSONException {
    super(host);
    this.host = host;
    ink = light ? 0xff211e3f : 0xfffaf8ff;
    muted = light ? 0xff625d80 : 0xffbebad4;
    tint = light ? 0x1046359c : 0x12ffffff;
    accent = light ? 0xff5645bf : 0xffd6cfff;
    onAccent = light ? Color.WHITE : 0xff21193f;
    setOrientation(VERTICAL);
    setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    setSaveFromParentEnabled(false);

    LinearLayout money = new LinearLayout(host);
    money.setGravity(Gravity.CENTER_VERTICAL);
    TextView rupee = new TextView(host);
    rupee.setText("₹");
    rupee.setTextColor(accent);
    rupee.setTextSize(24);
    rupee.setPadding(dp(5),0,dp(8),0);
    money.addView(rupee);
    amount = field("0", 12);
    amount.setContentDescription("Amount in rupees");
    amount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
    amount.setImeOptions(EditorInfo.IME_ACTION_NEXT);
    amount.setTextSize(29);
    amount.setTypeface(Typeface.DEFAULT_BOLD);
    amount.setText(draft.getString("amount"));
    amount.setSelection(amount.length());
    money.addView(amount, new LayoutParams(0,-2,1));
    TextView today = new TextView(host);
    today.setText("Today");
    today.setTextColor(muted);
    today.setTextSize(13);
    today.setPadding(dp(8),0,dp(6),0);
    money.addView(today);
    row(money, 54, 3);

    categories = new RadioGroup(host);
    categories.setOrientation(HORIZONTAL);
    categories.setBackground(shape(tint,24));
    JSONArray choices = draft.getJSONArray("categories");
    for (int i=0; i<choices.length(); i++) {
      RadioButton tab = new RadioButton(host);
      tab.setId(View.generateViewId());
      tab.setButtonDrawable(null);
      tab.setGravity(Gravity.CENTER);
      tab.setPadding(0,0,0,0);
      tab.setText(choices.getString(i));
      tab.setTextSize(14);
      tab.setFilterTouchesWhenObscured(true);
      tab.setMinHeight(dp(48));
      categories.addView(tab,new RadioGroup.LayoutParams(0,-2,1));
      if (choices.getString(i).equals(draft.getString("category"))) categories.check(tab.getId());
    }
    categories.setOnCheckedChangeListener((group,id) -> styleTabs());
    styleTabs();
    row(categories,48,5);

    JSONArray accounts = draft.getJSONArray("accounts");
    ids = new String[accounts.length()];
    names = new String[accounts.length()];
    for (int i=0;i<accounts.length();i++) {
      JSONObject item = accounts.getJSONObject(i);
      ids[i] = item.getString("id");
      names[i] = item.getString("name");
      if (ids[i].equals(draft.optString("accountId"))) selected=i;
    }
    account = button(tint, ink);
    account.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    account.setSingleLine();
    account.setEllipsize(TextUtils.TruncateAt.END);
    showSelection();
    if (ids.length > 1) account.setOnClickListener(v -> {
      hideKeyboard();
      picker = new AlertDialog.Builder(host)
          .setTitle("Payment account")
          .setSingleChoiceItems(names,selected,(dialog,index) -> {
            selected=index;
            showSelection();
            clearError();
            dialog.dismiss();
          }).setNegativeButton("Cancel",null).create();
      picker.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
      picker.show();
    });
    else account.setClickable(false);
    row(account,48,8);

    note = field("Add a note (optional)", 180);
    note.setBackground(shape(tint,16));
    note.setPadding(dp(15),0,dp(15),0);
    note.setImeOptions(EditorInfo.IME_ACTION_DONE);
    note.setText(draft.getString("note"));
    note.setOnEditorActionListener((v,action,key) -> {
      if (action != EditorInfo.IME_ACTION_DONE) return false;
      hideKeyboard();
      return true;
    });
    amount.setOnEditorActionListener((v,action,key) -> {
      if (action != EditorInfo.IME_ACTION_NEXT) return false;
      note.requestFocus();
      return true;
    });
    row(note,48,8);

    error = new TextView(host);
    error.setTextSize(13);
    error.setTextColor(muted);
    error.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    clearError();
    amount.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
      public void onTextChanged(CharSequence s,int start,int before,int count) { clearError(); }
      public void afterTextChanged(android.text.Editable s) {}
    });
    row(error,0,8);
    save = button(accent,onAccent);
    save.setText("Save expense");
    save.setTypeface(Typeface.DEFAULT_BOLD);
    save.setOnClickListener(v -> {
      if (!save.isEnabled()) return;
      String value = amount.getText().toString().trim();
      if (!value.matches("[0-9]{1,9}(?:[.][0-9]{1,2})?") || Double.parseDouble(value)<=0) {
        showError("Enter an amount above zero with up to two decimal places.");
        amount.requestFocus();
        return;
      }
      if (selected<0) { showError("Choose a payment account."); return; }
      RadioButton choice = categories.findViewById(categories.getCheckedRadioButtonId());
      if (choice==null) { showError("Choose a category."); return; }
      hideKeyboard();
      clearError();
      setBusy(true);
      try {
        submit.accept(new JSONObject().put("type","save").put("amount",value)
            .put("accountId",ids[selected]).put("category",choice.getText().toString())
            .put("note",note.getText().toString()));
      } catch (JSONException invalid) { showError("Check the entry and try again."); }
    });
    row(save,50,10);
  }

  private void clearError() {
    error.setVisibility(GONE);
  }

  private void showSelection() {
    account.setText(selected < 0 ? "Choose account   ▾" :
        "From   ·   " + names[selected] + (ids.length>1 ? "   ▾" : ""));
  }

  private void styleTabs() {
    for (int i=0; i<categories.getChildCount(); i++) {
      RadioButton tab = (RadioButton)categories.getChildAt(i);
      tab.setTextColor(tab.isChecked() ? onAccent : muted);
      tab.setBackground(shape(tab.isChecked() ? accent : Color.TRANSPARENT,24));
    }
  }

  private void setBusy(boolean busy) {
    save.setEnabled(!busy);
    amount.setEnabled(!busy);
    note.setEnabled(!busy);
    account.setEnabled(!busy);
    for (int i=0;i<categories.getChildCount();i++) categories.getChildAt(i).setEnabled(!busy);
    save.setText(busy ? "Saving…" : "Save expense");
  }

  void showError(String text) {
    setBusy(false);
    error.setText(text);
    error.setVisibility(VISIBLE);
  }

  private void hideKeyboard() {
    host.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(),0);
  }

  private EditText field(String hint,int limit) {
    EditText input = new EditText(host);
    input.setSingleLine();
    input.setBackground(null);
    input.setPadding(0,0,0,0);
    input.setTextColor(ink);
    input.setHintTextColor(muted);
    input.setHint(hint);
    input.setTextSize(16);
    input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
    input.setFilterTouchesWhenObscured(true);
    return input;
  }

  private Button button(int fill,int color) {
    Button b = new Button(host);
    b.setAllCaps(false);
    b.setTextSize(15);
    b.setTextColor(color);
    b.setPadding(dp(15),0,dp(15),0);
    b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35ffffff),shape(fill,20),null));
    b.setFilterTouchesWhenObscured(true);
    return b;
  }

  private GradientDrawable shape(int color,int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  private void row(View v,int minHeight,int gap) {
    v.setMinimumHeight(dp(minHeight));
    LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT);
    lp.topMargin = dp(gap);
    addView(v,lp);
  }

  private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density*value); }

  @Override protected void onDetachedFromWindow() {
    if (picker!=null) picker.dismiss();
    super.onDetachedFromWindow();
  }
}
