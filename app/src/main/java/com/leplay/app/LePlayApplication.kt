package com.leplay.app

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.leplay.app.potoken.PoTokenGenerator
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor

// 0.1.8-test4 bisect build: test1 to test3 all force closed before any
// UI and before the crash recorder could show anything, so this build
// removes OpenTune from app startup entirely. The Application is plain
// LePlay again (OpenTuneApp is NOT the superclass and its onCreate chain
// never runs); only LePlay's own inits run, exactly as in 0.1.7. If this
// build opens, the poison is in OpenTune's startup presence (its
// Application chain or class loading); if it still dies, the poison is
// in the merged artifacts (manifest, providers, dex). The Music tab
// still launches OpenTune's activity, but without its Application init
// it is expected to misbehave in this build; that is not what test4
// measures.
class LePlayApplication : Application(), ImageLoaderFactory {

    companion object {
        lateinit var appContext: Context
            private set
    }

    override fun onCreate() {
        super.onCreate()
        StartupCrash.installHandler(this)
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
