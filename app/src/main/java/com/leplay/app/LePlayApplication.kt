package com.leplay.app

import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.opentune.OpenTuneApp
import coil.memory.MemoryCache
import com.leplay.app.potoken.PoTokenGenerator
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor

// Since 0.1.8-test1 the application also carries OpenTune (the Music
// section): its onCreate runs first via super, then LePlay's own inits.
class LePlayApplication : OpenTuneApp(), ImageLoaderFactory {

    companion object {
        lateinit var appContext: Context
            private set
    }

    override fun onCreate() {
        // 0.1.8-test3 diagnostic: test2 still force closed with no dialog,
        // so the failure sits outside the OpenTune half that test2 caught:
        // either LePlay's own init list below (running against the
        // transplant's newer Media3, OkHttp and coroutines) or the first
        // composition. Both halves are now caught and recorded separately,
        // and the recorded trace is shown by MainActivity in a plain
        // Android dialog before any Compose UI starts.
        StartupCrash.installHandler(this)
        runCatching { super.onCreate() }
            .exceptionOrNull()?.let { StartupCrash.record(this, it) }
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
