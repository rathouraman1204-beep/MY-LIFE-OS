package life.os.mobile;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Build;
import android.view.*;
import android.widget.FrameLayout;

/** Shrink the actual child viewport, including on ROMs with late or missing IME insets. */
final class WindowFit {
  private final Rect frame = new Rect();
  private final int[] origin = new int[2];
  private final FrameLayout root;
  private int left, top, right, bottom;

  WindowFit(Activity host, FrameLayout root) {
    this.root = root;
    if (Build.VERSION.SDK_INT >= 30) {
      host.getWindow().setDecorFitsSystemWindows(false);
      root.setOnApplyWindowInsetsListener((v, insets) -> {
        android.graphics.Insets edges = insets.getInsets(WindowInsets.Type.systemBars()
            | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
        left = edges.left;
        top = edges.top;
        right = edges.right;
        bottom = edges.bottom;
        apply();
        return WindowInsets.CONSUMED;
      });
    }
    root.getViewTreeObserver().addOnGlobalLayoutListener(this::apply);
    root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(View v) { v.requestApplyInsets(); }
      public void onViewDetachedFromWindow(View v) {}
    });
  }

  private void apply() {
    int height = root.getHeight();
    if (height <= 0) return;
    root.getWindowVisibleDisplayFrame(frame);
    root.getLocationOnScreen(origin);
    // Both measurements describe the same occlusion. adjustResize may already
    // have moved the bottom edge, so measure against the root, not the screen.
    int start = top, end = bottom;
    if (!frame.isEmpty() && frame.bottom > origin[1]) {
      start = Math.max(top, frame.top - origin[1]);
      end = Math.max(bottom, origin[1] + height - frame.bottom);
    }
    if (start + end >= height) return;
    if (root.getPaddingBottom()!=end || root.getPaddingTop()!=start ||
        root.getPaddingLeft()!=left || root.getPaddingRight()!=right)
      root.setPadding(left,start,right,end);
  }
}
