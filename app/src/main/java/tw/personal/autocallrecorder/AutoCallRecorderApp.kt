package tw.personal.autocallrecorder

import android.app.Application
import tw.personal.autocallrecorder.core.RecordingCoordinator

class AutoCallRecorderApp : Application() {

    lateinit var coordinator: RecordingCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        coordinator = RecordingCoordinator(applicationContext)
    }
}
