package kz.halalcheck

import android.app.Application
import androidx.work.Configuration
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kz.halalcheck.data.Database
import kz.halalcheck.data.Settings
import okhttp3.OkHttpClient

class HalalApp : Application(), Configuration.Provider {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings by lazy { Settings(this) }
    val http by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS).build() }

    /** Goes up when something that changes how the widgets look has changed. */
    val widgetLook = MutableStateFlow(0)

    /** Starts loading with the process, so the list is usually ready before the first key press. */
    lateinit var database: Deferred<Database>
        private set

    override fun onCreate() {
        super.onCreate()
        database = scope.async { Database.load(this@HalalApp) }
    }

    // The widget library needs WorkManager. Starting it on demand keeps app launch fast.
    override val workManagerConfiguration get() = Configuration.Builder().build()
}
