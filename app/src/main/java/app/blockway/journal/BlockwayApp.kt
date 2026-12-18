package app.blockway.journal

import android.app.Application
import app.blockway.journal.alarms.Alarms

class BlockwayApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Alarms.createChannels(this)
    }
}
