package life.os.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;

import static android.view.View.MeasureSpec.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, manifest=Config.NONE, qualifiers="w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ExpenseEditorTest {
  private void verify(int widthDp, boolean light) throws Exception {
    Activity host = Robolectric.buildActivity(Activity.class).setup().get();
    float density = host.getResources().getDisplayMetrics().density;
    JSONObject draft = new JSONObject("{\"category\":\"Petrol\",\"amount\":\"\",\"note\":\"\","
        + "\"categories\":[\"Food\",\"Petrol\",\"Other\"],\"accountId\":\"\","
        + "\"accounts\":[{\"id\":\"bank\",\"name\":\"Main UPI account\"},{\"id\":\"cash\",\"name\":\"Wallet\"}]}");
    List<JSONObject> sent = new ArrayList<>();
    ExpenseEditor editor = new ExpenseEditor(host,light,draft,sent::add);
    ScrollView scroll = new ScrollView(host);
    scroll.addView(editor,new FrameLayout.LayoutParams(-1,-2));
    host.setContentView(scroll);

    EditText amount = (EditText)((LinearLayout)editor.getChildAt(0)).getChildAt(1);
    RadioGroup group = (RadioGroup)editor.getChildAt(1);
    Button account = (Button)editor.getChildAt(2);
    EditText note = (EditText)editor.getChildAt(3);
    Button save = (Button)editor.getChildAt(5);
    assertTrue(((RadioButton)group.getChildAt(1)).isChecked());
    save.performClick();
    assertTrue(sent.isEmpty());
    amount.setText("150.50");
    save.performClick();
    assertTrue(sent.isEmpty());
    account.performClick();
    AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
    dialog.getListView().performItemClick(null,1,1);
    assertTrue(account.getText().toString().contains("Wallet"));
    assertEquals(View.GONE,editor.getChildAt(4).getVisibility());
    note.setText("Fuel stop");

    // The space inside the assistant sheet excludes its header, margins and padding.
    int width = Math.round(widthDp*density);
    scroll.measure(makeMeasureSpec(width,EXACTLY),makeMeasureSpec(Math.round(330*density),AT_MOST));
    scroll.layout(0,0,width,scroll.getMeasuredHeight());
    assertEquals(width,editor.getWidth());
    assertTrue(editor.getHeight()/density <= 325f);
    for (int i=0; i<editor.getChildCount(); i++) {
      View row = editor.getChildAt(i);
      assertTrue(row.getLeft()>=0 && row.getRight()<=width);
    }
    assertTrue(save.getBottom()<=scroll.getHeight());

    // With the keyboard up, scrolling the sheet must still reach Save.
    scroll.measure(makeMeasureSpec(width,EXACTLY),makeMeasureSpec(Math.round(185*density),EXACTLY));
    scroll.layout(0,0,width,scroll.getMeasuredHeight());
    scroll.scrollTo(0,editor.getHeight());
    assertTrue(save.getBottom()-scroll.getScrollY()<=scroll.getHeight());
    group.getChildAt(2).performClick();
    save.performClick();
    assertFalse(save.isEnabled());
    assertEquals(1,sent.size());
    JSONObject payload = sent.get(0);
    assertEquals("cash",payload.getString("accountId"));
    assertEquals("150.50",payload.getString("amount"));
    assertEquals("Other",payload.getString("category"));
    assertEquals("Fuel stop",payload.getString("note"));
    editor.showError("Check your account.");
    assertTrue(save.isEnabled());
    assertEquals("150.50",amount.getText().toString());
    assertEquals("Fuel stop",note.getText().toString());
    host.finish();
  }

  @Test public void largerText() throws Exception {
    RuntimeEnvironment.setFontScale(1.45f);
    try { verify(302,true); } finally { RuntimeEnvironment.setFontScale(1.0f); }
  }

  @Test public void compact() throws Exception {
    verify(258,false);
    verify(298,true);
    verify(350,false);
  }
}
