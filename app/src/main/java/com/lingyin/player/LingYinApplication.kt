package com.lingyin.player

import android.app.Application
import com.lingyin.player.data.db.MusicDatabase
import com.lingyin.player.data.importer.LocalMusicImporter
import com.lingyin.player.data.prefs.AppPreferences
import com.lingyin.player.player.PlayerController

class LingYinApplication : Application() {

    lateinit var database: MusicDatabase
        private set

    lateinit var preferences: AppPreferences
        private set

    lateinit var importer: LocalMusicImporter
        private set

    lateinit var playerController: PlayerController
        private set

    override fun onCreate() {
        super.onCreate()
        database = MusicDatabase.getInstance(this)
        preferences = AppPreferences(this)
        importer = LocalMusicImporter(this, database.musicDao())
        playerController = PlayerController(this, preferences)
    }
}
