package com.vabxsen.caden

import android.app.Application
import android.os.Build
import android.os.StrictMode
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class CadenApplication : Application() {
    override fun onCreate() {
        if (BuildConfig.DEBUG) enableStrictMode()
        super.onCreate()
    }

    /** Debug builds log any disk or network access on the main thread, and leaked resources. */
    private fun enableStrictMode() {
        val threadPolicy = StrictMode.ThreadPolicy.Builder().detectAll()
        // The VM policy's activity-leak check forces a garbage collection each time an activity closes, and the
        // thread policy then reports that collection as the app's own. Caden never asks for one.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) threadPolicy.permitExplicitGc()
        StrictMode.setThreadPolicy(threadPolicy.penaltyLog().build())
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectAll()
                .penaltyLog()
                .build(),
        )
    }
}
