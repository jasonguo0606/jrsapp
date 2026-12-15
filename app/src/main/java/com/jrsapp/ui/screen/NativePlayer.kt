package com.jrsapp.ui.screen

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.jrsapp.data.model.VideoSource
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicLong

private const val PLAYER_TAG = "NativePlayer"

@Composable
internal fun WebResolver(web: WebRequest, viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val url = web.url
    val webView = remember(context, web) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val uri = request?.url ?: return null
                    if (uri.path?.endsWith("/paps.html", ignoreCase = true) != true ||
                        uri.getQueryParameter("id").isNullOrBlank()
                    ) return null
                    Log.d(PLAYER_TAG, "web player handoff host=${uri.host}")
                    view?.post { viewModel.onWebPlayerSource(web, uri.toString()) }
                    return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
            }
            webChromeClient = WebChromeClient()
            setBackgroundColor(android.graphics.Color.BLACK)
            loadUrl(url)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    key(web) {
        AndroidView(factory = { webView }, modifier = Modifier.size(1.dp))
    }
    DisposableEffect(webView, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> webView.onPause()
                Lifecycle.Event.ON_RESUME -> webView.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            webView.let {
                (it.parent as? ViewGroup)?.removeView(it)
                it.stopLoading()
                it.destroy()
            }
        }
    }
}

@Composable
internal fun ObservePlaybackEnvironment(vm: PlayerViewModel, paused: Boolean) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val connectivity = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    DisposableEffect(vm, lifecycle, paused) {
        var disposed = false
        var currentNetwork = connectivity?.activeNetwork
        var registered = false
        fun update() {
            if (!disposed) vm.setPlaybackEnvironment(
                playing = !paused && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
                connected = !registered || currentNetwork != null
            )
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                currentNetwork = network
                update()
            }

            override fun onLost(network: Network) {
                if (currentNetwork != network) return
                currentNetwork = null
                update()
            }
        }
        val observer = LifecycleEventObserver { _, _ -> update() }
        registered = connectivity != null && runCatching {
            connectivity.registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper()))
        }.isSuccess
        lifecycle.addObserver(observer)
        update()
        onDispose {
            disposed = true
            lifecycle.removeObserver(observer)
            if (registered) connectivity?.unregisterNetworkCallback(callback)
        }
    }
}

@Composable
internal fun rememberNativePlayer(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    shouldPlay: Boolean,
    onHeadphonesDisconnected: () -> Unit
): ExoPlayer? {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val selection = state.display
    val source = selection?.source
    val frames = remember(selection?.attempt) { AtomicLong() }
    val play by rememberUpdatedState(shouldPlay)
    val disconnected by rememberUpdatedState(onHeadphonesDisconnected)
    val player = remember(selection?.attempt) {
        source?.let { videoSource ->
            val dataSourceFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36")
                .setDefaultRequestProperties(buildPlayerRequestHeaders(videoSource))

            ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
                .apply {
                    Log.d(PLAYER_TAG, "prepare source type=${videoSource.type}")
                    val mediaItemBuilder = MediaItem.Builder().setUri(videoSource.url)
                    mediaMimeType(videoSource)?.let(mediaItemBuilder::setMimeType)
                    setMediaItem(mediaItemBuilder.build())
                    setHandleAudioBecomingNoisy(true)
                    // Renderer thread. Count video progress without invalidating Compose per frame.
                    setVideoFrameMetadataListener { _, _, _, _ ->
                        if (frames.get() != 0L) frames.incrementAndGet()
                    }
                    addListener(object : Player.Listener {
                        override fun onRenderedFirstFrame() {
                            Log.d(PLAYER_TAG, "renderedFirstFrame")
                            frames.compareAndSet(0L, 1L)
                            viewModel.onFirstFrame(selection.attempt)
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            Log.e(PLAYER_TAG, "playerError code=${error.errorCodeName}")
                        }

                        override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) {
                            Log.d(PLAYER_TAG, "playWhenReady=$ready reason=$reason")
                            if (!ready && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
                                disconnected()
                            }
                        }

                        override fun onVideoSizeChanged(videoSize: VideoSize) {
                            Log.d(PLAYER_TAG, "videoSize=${videoSize.width}x${videoSize.height}")
                        }
                    })
                }
        }
    }
    DisposableEffect(player) { onDispose { player?.release() } }
    if (player != null) {
        DisposableEffect(player, lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP -> {
                        player.pause()
                        if (player.isCurrentMediaItemLive) player.stop()
                    }
                    Lifecycle.Event.ON_START -> {
                        if (player.playbackState == Player.STATE_IDLE) {
                            player.seekToDefaultPosition()
                            player.prepare()
                        }
                        player.playWhenReady = play
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(player, shouldPlay) {
            player.playWhenReady = shouldPlay && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        val monitor = shouldPlay && !state.castingInProgress && selection?.attempt == state.target.attempt
        LaunchedEffect(player, monitor, lifecycleOwner) {
            if (!monitor || selection == null) return@LaunchedEffect
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val watchdog = PlaybackWatchdog(SystemClock.elapsedRealtime())
                while (true) {
                    delay(500)
                    if (player.playerError != null ||
                        (player.playbackState == Player.STATE_ENDED && player.isCurrentMediaItemLive)) {
                        viewModel.onPlaybackError(selection.attempt)
                        break
                    }
                    if (player.playbackState == Player.STATE_ENDED && frames.get() > 0) continue
                    val event = watchdog.sample(SystemClock.elapsedRealtime(), frames.get(),
                        player.playbackState == Player.STATE_BUFFERING)
                    when (event) {
                        PlaybackWatchdog.Event.STABLE -> viewModel.onPlaybackStable(selection.attempt)
                        PlaybackWatchdog.Event.NO_FIRST_FRAME, PlaybackWatchdog.Event.STALLED -> {
                            Log.w(PLAYER_TAG, "playback timeout: $event")
                            viewModel.onPlaybackError(selection.attempt,
                                firstFrameTimeout = event == PlaybackWatchdog.Event.NO_FIRST_FRAME)
                            break
                        }
                        null -> Unit
                    }
                }
            }
        }
    }
    return player
}

private fun buildPlayerRequestHeaders(source: VideoSource): Map<String, String> =
    buildMap {
        source.referer?.let { put("Referer", it) }
        extractOrigin(source.referer)?.let { put("Origin", it) }
        put("Accept", "*/*")
        put("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        put("Connection", "keep-alive")
    }

private fun extractOrigin(referer: String?): String? =
    referer?.let {
        runCatching {
            val uri = Uri.parse(it)
            "${uri.scheme}://${uri.host}" + uri.port.takeIf { port -> port > 0 }?.let { port -> ":$port" }.orEmpty()
        }.getOrNull()
    }

private fun mediaMimeType(source: VideoSource): String? =
    when (source.type) {
        com.jrsapp.data.model.VideoSourceType.HLS -> "application/x-mpegURL"
        com.jrsapp.data.model.VideoSourceType.MP4 -> "video/mp4"
        com.jrsapp.data.model.VideoSourceType.FLV -> "video/x-flv"
        com.jrsapp.data.model.VideoSourceType.UNKNOWN -> null
    }

internal fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
