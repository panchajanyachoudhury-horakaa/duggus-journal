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
        setContent { if (BuildConfig.IS_MASTER) app.blockway.journal.master.MasterRoot() else BlockwayRoot(store) }
    }

    override fun onResume() {
        super.onResume()
        val ctx = applicationContext
        // Looks for a new version and, on his phone, for new settings from Journal Master.
        // Nothing is put in place until he taps Update on the card at camp.
        Thread {
            runCatching { app.blockway.journal.update.Updater.check(ctx) }
            if (!BuildConfig.IS_MASTER) runCatching { app.blockway.journal.family.KidSync.check(ctx) }
        }.start()
        if (!BuildConfig.IS_MASTER) Alarms.catchUp(this)
    }

    /** Leaving for another app mid-trip pauses the trip (turning the screen off does not). */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations || BuildConfig.IS_MASTER) return
        val ctx = applicationContext
        Thread { runCatching { app.blockway.journal.family.KidSync.upload(ctx) } }.start()
        val pm = getSystemService(PowerManager::class.java)
        val trip = store.value.activeTrip ?: return
        if (pm.isInteractive && trip.pausedAt == null && trip.remainingMs(System.currentTimeMillis()) > 0) {
            store.update { it.copy(activeTrip = trip.copy(pausedAt = System.currentTimeMillis(), autoPaused = true)) }
            Alarms.cancelTripEnd(this)
        }
    }
}
