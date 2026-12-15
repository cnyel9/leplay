package com.opentune

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.opentune.data.BootstrapLog
import com.opentune.data.Http
import com.opentune.data.MusicRepository
import com.opentune.data.subsonic.Subsonic
import com.opentune.ui.ScreenCache
import okio.Path.Companion.toOkioPath

/**
 * NepTune's Application, kept for its Coil 3 factory and init sequence.
 * Inside LePlay this class is never the registered Application:
 * LePlayApplication is, and LeMusic startup runs deferred through
 * [LeMusicBootstrap] the first time the LeMusic tab (or a background
 * entry point) needs it, never during LePlay's own cold start.
 */
class OpenTuneApp : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader = buildImageLoader(context)

    override fun onCreate() {
        super.onCreate()
        initMusic(this)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (LeMusicBootstrap.started) {
            com.opentune.i18n.Tr.use(this, com.opentune.ui.theme.AppLanguages.selected(this).tag)
        }
    }

    companion object {
        fun buildImageLoader(context: PlatformContext): ImageLoader =
            ImageLoader.Builder(context)
                .components {
                    add(com.opentune.ui.components.OneFetchPerImage())
                    add(OkHttpNetworkFetcherFactory(callFactory = { Http.client }))
                    add(coil3.svg.SvgDecoder.Factory())
                    add(coil3.map.Mapper<String, String> { data, _ -> com.opentune.data.library.LibraryArtwork.local(data) })
                    add(coil3.map.Mapper<String, String> { data, _ -> if (Subsonic.isCoverRef(data)) Subsonic.resolveCover(data) else null })
                }
                // LePlay already gives Coil 2 a quarter of the heap for
                // video thumbnails; Coil 3 gets a smaller share so the two
                // together stay sane on a low-memory phone.
                .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.12).build() }
                .diskCache {
                    DiskCache.Builder()
                        .directory(context.cacheDir.resolve("opentune_image_cache").toOkioPath())
                        .maxSizeBytes(100L * 1024 * 1024)
                        .build()
                }
                .crossfade(200)
                .build()

        /** The standalone app's onCreate body, per-step guarded. */
        fun initMusic(app: Application) {
            BootstrapLog.step(app, "ui:CrashLog.install") { com.opentune.data.CrashLog.install(app) }
            BootstrapLog.step(app, "ui:region") {
                com.opentune.data.innertube.Innertube.regionOverride = com.opentune.data.UserCountry.quick(app)
            }
            BootstrapLog.step(app, "ui:hooks") {
                com.opentune.data.AppHooks.onPlayerChanged = { context, player ->
                    com.opentune.widget.NowPlayingWidget.refresh(context, player)
                    com.opentune.lyrics.LyricsOutside.onPlayer(player)
                }
                com.opentune.playback.PlaybackHooks.sessionArtwork = { SessionArtwork(it) }
                // LePlay transplant: music keeps its own notification
                // channel and id, apart from LePlay's video service
                // (Media3's default id 1001 would collide).
                com.opentune.playback.PlaybackHooks.notificationProvider = { context ->
                    androidx.media3.session.DefaultMediaNotificationProvider.Builder(context)
                        .setChannelId("opentune_playback")
                        .setNotificationId(1002)
                        .build()
                }
                com.opentune.data.AppHooks.onPlayerStopped = { context ->
                    com.opentune.widget.NowPlayingWidget.stopped(context)
                    com.opentune.lyrics.LyricsOutside.onPlayer(null)
                }
            }
            BootstrapLog.step(app, "ui:locale") {
                // Guarded: some OEMs report an empty locale list.
                com.opentune.ui.theme.AppLanguages.wrap(app).resources.configuration.locales
                    .takeIf { !it.isEmpty }?.get(0)
                    ?.let { java.util.Locale.setDefault(it) }
                com.opentune.i18n.Tr.use(app, com.opentune.ui.theme.AppLanguages.selected(app).tag)
            }
            BootstrapLog.step(app, "ui:telegram") {
                if (com.opentune.telegram.TdlibPresence.packaged(app)) {
                    com.opentune.data.telegram.Telegram.clientFactory = { com.opentune.telegram.TdlTelegramClient() }
                }
            }
            BootstrapLog.step(app, "ui:Core.init") { com.opentune.data.Core.init(app) }
            BootstrapLog.step(app, "ui:tips") {
                com.opentune.data.tips.Tips.init(app)
                com.opentune.data.tips.Tips.welcoming = {
                    com.opentune.data.settings.AppSettings.ui.value.welcome == com.opentune.data.settings.WelcomeState.DUE
                }
            }
            BootstrapLog.step(app, "ui:OutputEqualizer") { com.opentune.playback.OutputEqualizer.start(app) }
            // No retireAppIcons / LauncherShortcuts: LePlay owns the
            // launcher icon and its shortcuts.
            BootstrapLog.step(app, "ui:RecognizeWidget") { com.opentune.widget.RecognizeWidget.refresh(app) }
            BootstrapLog.step(app, "ui:lyrics-outside") {
                // Floating overlay stays off in this build (no
                // SYSTEM_ALERT_WINDOW); widget lyrics still work.
                com.opentune.lyrics.LyricsOutside.install(app, com.opentune.widget.WidgetLyrics)
            }
            BootstrapLog.step(app, "ui:spotify-account") {
                com.opentune.data.spotify.SpotifyWebPlayer.account = {
                    if (com.opentune.ui.spotify.SpotifyConnection.connected.value) com.opentune.ui.spotify.SpotifyConnection.cookie() else null
                }
            }
            BootstrapLog.step(app, "ui:home-cache") {
                MusicRepository.init(app)?.let { saved ->
                    ScreenCache.put(com.opentune.ui.home.homeCacheKey(locale = MusicRepository.savedHomeLocale ?: MusicRepository.homeLocale()), saved, at = MusicRepository.homeSavedAt)
                }
            }
            BootstrapLog.step(app, "ui:Welcome.settle") { com.opentune.data.Welcome.settle(app) }
        }
    }
}
