package com.pronectis.mapavivo

import android.app.Application

class MapaVivoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        AppIcons.migrate(this)
    }
}
