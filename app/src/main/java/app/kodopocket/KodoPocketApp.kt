package app.kodopocket

import android.app.Application
import kotlinx.coroutines.launch

class KodoPocketApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AppLocale.applyFirstRunDefault(this, container.settings)
        container.applicationScope.launch { runCatching { container.cards.sweepPictures() } }
    }
}
