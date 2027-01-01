package com.pronectis.mapavivo

import android.app.Application
import android.os.UserManager

class MapaVivoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        Skin.start(this)
        // Después de reiniciar, una alarma puede abrir la app antes del primer desbloqueo: ahí lo demás todavía no se puede leer.
        if (getSystemService(UserManager::class.java).isUserUnlocked) AppIcons.migrate(this)
        Clocks.sync(this)
    }
}
