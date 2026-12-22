package ro.pdm.filmeseriale

import android.app.Application

class FilmsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.initialize(this)
    }
}
