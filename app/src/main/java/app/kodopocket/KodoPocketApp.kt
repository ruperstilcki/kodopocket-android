package app.kodopocket

import android.app.Application

class KodoPocketApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AppLocale.applyFirstRunDefault(this, container.settings)
    }
}
