package wael.downloader

import android.app.Application
import wael.downloader.data.DownloadBus
import wael.downloader.data.Engine
import wael.downloader.data.LibraryStore
import wael.downloader.data.SettingsStore

class NovaApp : Application() {

    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(this)
        LibraryStore.init(this)
        DownloadBus.init(this)
        Engine.prepare(this)
    }
}
