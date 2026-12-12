package ai.nexus.app.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import ai.nexus.app.listen.ListenActivity

/** A Quick Settings tile: pull down, tap, talk. */
class TalkTile : TileService() {

    override fun onStartListening() {
        qsTile?.apply { state = Tile.STATE_INACTIVE; label = "Jarvis"; updateTile() }
    }

    override fun onClick() {
        val i = Intent(this, ListenActivity::class.java).setAction("ai.nexus.app.TALK")
            .putExtra(ListenActivity.EXTRA_FROM, "tile").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 3, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION") startActivityAndCollapse(i)
        }
    }
}
