package life.os.mobile;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class JarvisTile extends TileService {
  @Override public void onStartListening() {
    Tile tile = getQsTile();
    if (tile != null) {
      tile.setState(Tile.STATE_INACTIVE);
      tile.updateTile();
    }
  }

  @Override public void onClick() {
    if (isLocked()) unlockAndRun(this::open);
    else open();
  }

  @SuppressWarnings("deprecation")
  private void open() {
    Intent panel = new Intent(this, AssistActivity.class)
        .setAction(Intent.ACTION_ASSIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    if (Build.VERSION.SDK_INT >= 34)
      startActivityAndCollapse(PendingIntent.getActivity(this, 72, panel,
          PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    else startActivityAndCollapse(panel);
  }
}
