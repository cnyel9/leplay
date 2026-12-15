package com.opentune.data

import android.app.Application
import com.opentune.data.account.AccountStore
import com.opentune.data.autoeq.AutoEq
import com.opentune.data.covers.AlbumCovers
import com.opentune.data.download.Downloads
import com.opentune.data.history.History
import com.opentune.data.innertube.InnerTubeXResolver
import com.opentune.data.innertube.UpgradedTracks
import com.opentune.data.lastfm.LastFm
import com.opentune.data.library.LibraryStore
import com.opentune.data.listenbrainz.ListenBrainz
import com.opentune.data.settings.AppSettings
import com.opentune.data.subsonic.Subsonic
import com.opentune.playback.QueueStore

/** Starts the shared services, in the order they depend on each other. */
object Core {
    /**
     * [phone] is false on the watch, which leaves out what only the phone
     * and TV app does: new-release alerts, update checks and usage counts.
     */
    @Volatile private var initialized = false

    fun init(app: Application, phone: Boolean = true, form: String = if (phone) "phone" else "tv") {
        // LePlay transplant: deferred, idempotent, per-step guarded.
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initLocked(app, phone, form)
            initialized = true
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun initLocked(app: Application, phone: Boolean, form: String) {
        // Media3's warnings and errors (a failed load, a decoder that won't
        // start) into the app's own log as well as logcat, for "Copy log".
        androidx.media3.common.util.Log.setLogger(object : androidx.media3.common.util.Log.Logger {
            private val system = androidx.media3.common.util.Log.Logger.DEFAULT
            override fun d(tag: String, message: String, throwable: Throwable?) = system.d(tag, message, throwable)
            override fun i(tag: String, message: String, throwable: Throwable?) = system.i(tag, message, throwable)
            override fun w(tag: String, message: String, throwable: Throwable?) {
                AppLog.add('W', tag, message, throwable)
                system.w(tag, message, throwable)
            }
            override fun e(tag: String, message: String, throwable: Throwable?) {
                AppLog.add('E', tag, message, throwable)
                system.e(tag, message, throwable)
            }
        })
        BootstrapLog.step(app, "core:AppSettings.init") { AppSettings.init(app) }
        BootstrapLog.step(app, "core:DataPolicy.init") { DataPolicy.init(app) }
        BootstrapLog.step(app, "core:LyricsTranslator.init") { com.opentune.data.lyrics.LyricsTranslator.init(app) }
        BootstrapLog.step(app, "core:RemoteConfig.init") { com.opentune.data.config.RemoteConfig.init(app) }
        BootstrapLog.step(app, "core:AddonStore.init") { com.opentune.data.addons.AddonStore.init(app) }
        BootstrapLog.step(app, "core:AddonOutput.init") { com.opentune.data.addons.AddonOutput.init(app) }
        BootstrapLog.step(app, "core:AddonStore.onChanged") { com.opentune.data.addons.AddonStore.onChanged = com.opentune.data.lossless.ExternalStreams::retryLookups }
        BootstrapLog.step(app, "core:History.init") { History.init(app) }
        BootstrapLog.step(app, "core:ListenedCollections.init") { com.opentune.data.history.ListenedCollections.init(app) }
        BootstrapLog.step(app, "core:ArtistPhotos.init") { com.opentune.data.covers.ArtistPhotos.init(app) }
        BootstrapLog.step(app, "core:ArtistGenres.init") { com.opentune.data.metadata.ArtistGenres.init(app) }
        BootstrapLog.step(app, "core:MixSnapshots.init") { com.opentune.data.history.MixSnapshots.init(app) }
        BootstrapLog.step(app, "core:HomeEngagement.init") { com.opentune.data.reco.HomeEngagement.init(app) }
        BootstrapLog.step(app, "core:LoudnessStore.init") { LoudnessStore.init(app) }
        BootstrapLog.step(app, "core:UpgradedTracks.init") { UpgradedTracks.init(app) }
        BootstrapLog.step(app, "core:QueueStore.init") { QueueStore.init(app) }
        BootstrapLog.step(app, "core:Together.init") { com.opentune.data.together.Together.init(app) }
        BootstrapLog.step(app, "core:Connect.init") { com.opentune.data.connect.Connect.init(app, form) }
        BootstrapLog.step(app, "core:LastFm.init") { LastFm.init(app) }
        BootstrapLog.step(app, "core:Subsonic.init") { Subsonic.init(app) }
        // Only where the app set a Telegram client (the phone); a no-op elsewhere.
        BootstrapLog.step(app, "core:Telegram.init") { com.opentune.data.telegram.Telegram.init(app) }
        BootstrapLog.step(app, "core:ListenBrainz.init") { ListenBrainz.init(app) }
        BootstrapLog.step(app, "core:DiscordRpc.init") { com.opentune.data.discord.DiscordRpc.init(app) }
        BootstrapLog.step(app, "core:HomeDismissals.init") { com.opentune.data.config.HomeDismissals.init(app) }
        BootstrapLog.step(app, "core:TasteModel.init") { com.opentune.data.reco.TasteModel.init(app) }
        BootstrapLog.step(app, "core:ListeningHabits.init") { com.opentune.data.reco.ListeningHabits.init(app) }
        BootstrapLog.step(app, "core:SongTraitStore.init") { com.opentune.data.reco.SongTraitStore.init(app) }
        BootstrapLog.step(app, "core:PlaylistListens.init") { com.opentune.data.reco.PlaylistListens.init(app) }
        BootstrapLog.step(app, "core:Audiobooks.init") { com.opentune.data.audiobooks.Audiobooks.init(app) }
        BootstrapLog.step(app, "core:Radio.init") { com.opentune.data.radio.Radio.init(app) }
        if (phone) {
            BootstrapLog.step(app, "core:AddonRefreshWorker.schedule") { com.opentune.data.addons.AddonRefreshWorker.schedule(app) }
            BootstrapLog.step(app, "core:NewReleases.init") { com.opentune.data.releases.NewReleases.init(app) }
            BootstrapLog.step(app, "core:UpdateCheck.init") { com.opentune.data.UpdateCheck.init(app) }
            BootstrapLog.step(app, "core:UpdateLock.init") { com.opentune.data.UpdateLock.init(app) }
            BootstrapLog.step(app, "core:UpdateCheck.schedule") { com.opentune.data.UpdateCheck.schedule(app) }
            BootstrapLog.step(app, "core:Usage.init") { com.opentune.data.Usage.init(app) }
        }
        // Spotify sign-in is gone; drop any tokens an earlier version kept.
        app.deleteSharedPreferences("spotify")
        // The waveform seek bar is gone; drop the waveforms an earlier version saved.
        java.io.File(app.filesDir, "waveforms").takeIf { it.exists() }?.let { dir -> Thread { dir.deleteRecursively() }.start() }
        BootstrapLog.step(app, "core:Podcasts.init") { com.opentune.data.podcasts.Podcasts.init(app) }
        BootstrapLog.step(app, "core:ResumePoints.init") { com.opentune.data.library.ResumePoints.init(app) }
        BootstrapLog.step(app, "core:VideoAvailability.init") { com.opentune.data.innertube.VideoAvailability.init(app) }
        BootstrapLog.step(app, "core:AlbumCovers.init") { AlbumCovers.init(app) }
        BootstrapLog.step(app, "core:SpotifyWebPlayer.init") { com.opentune.data.spotify.SpotifyWebPlayer.init(app) }
        BootstrapLog.step(app, "core:SpotifySync.init") { com.opentune.data.spotify.SpotifySync.init(app) }
        BootstrapLog.step(app, "core:AutoEq.init") { AutoEq.init(app) }
        // Not on a watch: nothing there reads the kept covers, and at every start it went through the
        // whole library's (a hash and a file each) and fetched the missing ones at full size.
        if (form != "watch") BootstrapLog.step(app, "core:LibraryArtwork.init") { com.opentune.data.library.LibraryArtwork.init(app) }
        BootstrapLog.step(app, "core:LibraryStore.init") { LibraryStore.init(app) }
        BootstrapLog.step(app, "core:Downloads.init") { Downloads.init(app) }
        BootstrapLog.step(app, "core:LyricsDisk.init") { com.opentune.data.lyrics.LyricsDisk.init(app) }
        BootstrapLog.step(app, "core:SaavnMatches.init") { com.opentune.data.lossless.SaavnMatches.init(app) }
        BootstrapLog.step(app, "core:PreloadPlanner.init") { com.opentune.playback.PreloadPlanner.init(app) }
        if (phone) BootstrapLog.step(app, "core:SmartDownloads.init") { com.opentune.data.download.SmartDownloads.init(app) }
        BootstrapLog.step(app, "core:DownloadedLists.init") { com.opentune.data.download.DownloadedLists.init(app) }
        BootstrapLog.step(app, "core:AccountStore.init") { AccountStore.init(app, KeystoreSealer("opentune.account.session")) }
        BootstrapLog.step(app, "core:LibraryCache.init") { com.opentune.data.library.LibraryCache.init(app) }
        // After library and account: it sends playlist changes still waiting, when signed in.
        BootstrapLog.step(app, "core:PlaylistSync.init") { com.opentune.data.library.PlaylistSync.init(app) }
        // On a watch a little after it opens: the whole liked list, page by page, took the CPU from its first screens.
        BootstrapLog.step(app, "core:LikedSync.init") { com.opentune.data.library.LikedSync.init(startAfterMs = if (form == "watch") 20_000 else 0) }
        // After the account and the followed artists: it keeps them in step with YouTube Music's subscriptions.
        if (phone) BootstrapLog.step(app, "core:ArtistSync.init") { com.opentune.data.releases.ArtistSync.init(app) }
        BootstrapLog.step(app, "core:InnerTubeXResolver.init") { InnerTubeXResolver.init(app) }
    }

    /**
     * Saves at once what's still waiting for its save (each store waits a moment
     * after a change, so a run of changes is written once): the app is leaving
     * the screen or the player is closing, and the process may go any moment.
     */
    fun flush() {
        LibraryStore.flush()
        History.flush()
        com.opentune.data.history.ListenedCollections.flush()
        Downloads.flush()
        com.opentune.data.telegram.Telegram.flush()
        com.opentune.data.settings.AppSettings.flush()
    }
}
