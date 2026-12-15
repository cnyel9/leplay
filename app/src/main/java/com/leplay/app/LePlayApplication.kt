package com.leplay.app

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.leplay.app.potoken.PoTokenGenerator
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor

// 0.1.8-test5: NepTune v1.2.0 transplanted as LeMusic. LePlay Home
// starts exactly like 0.1.7; LeMusic startup is deferred to first use
// (LeMusicBootstrap) after test1-test4 force closed before any UI with
// the music chain inside Application.onCreate.
class LePlayApplication : Application(), ImageLoaderFactory, androidx.work.Configuration.Provider {

    // LeMusic: WorkManager builds lazily on first getInstance (tab,
    // service, worker, reboot job), never in the provider phase.
    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().build()

    companion object {
        lateinit var appContext: Context
            private set
    }

    override fun onCreate() {
        super.onCreate()
        StartupCrash.installHandler(this)
        StartupCrash.breadcrumb(this, "app:onCreate")
        // LeMusic artwork loader (Coil 3), registered explicitly since
        // this Application is not NepTune's. Registration only; the
        // loader itself builds on first artwork request.
        runCatching {
            coil3.SingletonImageLoader.setSafe { context ->
                com.opentune.OpenTuneApp.buildImageLoader(context)
            }
        }.exceptionOrNull()?.let { StartupCrash.record(this, it) }
        runCatching { initLePlay() }
            .exceptionOrNull()?.let { StartupCrash.record(this, it) }
    }

    private fun initLePlay() {
        appContext = applicationContext
        TvMode.init(this)
        LanguageSettings.init(this)
        GlassQuality.init(this)
        GlassSettings.init(this)
        NetworkSpeed.init(this)
        PlaybackBandwidth.init(this)
        NewPipe.init(NewPipeDownloader.instance)


        val poTokenGenerator = PoTokenGenerator()
        poTokenGenerator.initialize()
        YoutubeStreamExtractor.setPoTokenProvider(LePlayPoTokenProvider(poTokenGenerator))


        YoutubeStreamExtractor.setFetchIosClient(true)
        HdrItags.install()
        ThemeSettings.init(this)
        HdrSupport.init(this)
        QualityPreference.init(this)
        PlaybackSpeed.init(this)
        AudioOnly.init(this)
        AudioTrackPreference.init(this)
        CaptionPreference.init(this)
        VideoGestureSettings.init(this)
        HapticsSettings.init(this)
        PlayerControlSettings.init(this)
        PipSettings.init(this)
        MiniPlayerSettings.init(this)
        ShortsSettings.init(this)
        ResumeStore.init(this)
        Account.init(this)
        SponsorBlock.init(this)
        SearchHistory.init(this)
        Downloads.init(this)

        // Note 53 item 6: the resolved-stream cache is intentionally NOT
        // wiped on network changes anymore. Switching WiFi to data used to
        // throw away every resolved stream, so even a video played minutes
        // earlier paid a full extraction again. Stale URLs are handled by
        // the playback recovery path, which re-resolves only the one video
        // that actually fails.
    }


    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .crossfade(180)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
        .build()
}
