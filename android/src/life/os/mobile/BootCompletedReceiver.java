package life.os.mobile;

import android.content.*;

public final class BootCompletedReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c,Intent i) {
    if (i==null || !ServiceHealthManager.wanted(c)) return;
    if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) ServiceHealthManager.restore(c,"Phone restarted");
    else if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) ServiceHealthManager.restore(c,"App updated");
  }
}
