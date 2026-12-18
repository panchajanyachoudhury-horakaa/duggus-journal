package app.blockway.journal

import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.blockway.journal.alarms.Alarms
import app.blockway.journal.data.Store
import app.blockway.journal.ui.BlockwayRoot

class MainActivity : ComponentActivity() {
    private val store by lazy { Store.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BlockwayRoot(store) }
    }

    override fun onResume() {
        super.onResume()
        Alarms.catchUp(this)
        checkForUpdate()
    }

    /** Looks for a new version; installs straight away when Android allows it without a prompt. */
    private fun checkForUpdate() {
        val ctx = applicationContext
        Thread {
            val r = app.blockway.journal.update.Updater.check(ctx) ?: return@Thread
            val idle = app.blockway.journal.data.Store.get(ctx).value.activeTrip == null
            if (idle && !app.blockway.journal.update.Updater.busy.value && app.blockway.journal.update.Updater.canUpdateSilently(ctx))
                app.blockway.journal.update.Updater.install(ctx, r)
        }.start()
    }

    /** Leaving for another app mid-trip pauses the trip (turning the screen off does not). */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        val pm = getSystemService(PowerManager::class.java)
        val trip = store.value.activeTrip ?: return
        if (pm.isInteractive && trip.pausedAt == null && trip.remainingMs(System.currentTimeMillis()) > 0) {
            store.update { it.copy(activeTrip = trip.copy(pausedAt = System.currentTimeMillis(), autoPaused = true)) }
            Alarms.cancelTripEnd(this)
        }
    }
}
