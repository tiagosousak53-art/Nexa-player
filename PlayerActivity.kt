package com.nexa.play

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.PlayerView
import java.util.Locale

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var pv: PlayerView
    private val tries = ArrayList<Pair<String, String?>>()
    private var idx = 0
    private var origUrl = ""
    private var startMs = 0L
    private var lastPos = 0L
    private var lastDur = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)

        origUrl = intent.getStringExtra("url") ?: ""
        startMs = intent.getLongExtra("start", 0L)
        findViewById<TextView>(R.id.title).text = intent.getStringExtra("title") ?: ""

        pv = findViewById(R.id.player_view)
        val bar = findViewById<View>(R.id.bar)
        pv.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { vis -> bar.visibility = vis }
        )
        findViewById<View>(R.id.back).setOnClickListener { finish() }
        findViewById<View>(R.id.audio).setOnClickListener { pick(C.TRACK_TYPE_AUDIO, "Áudio") }
        findViewById<View>(R.id.subs).setOnClickListener { pick(C.TRACK_TYPE_TEXT, "Legenda") }
        findViewById<View>(R.id.ext).setOnClickListener { external() }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, pv).let {
            it.hide(WindowInsetsCompat.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        buildTries()
    }

    // Lista de tentativas: o ExoPlayer tenta o próximo formato se o anterior falhar
    private fun buildTries() {
        val u = origUrl
        val l = u.lowercase(Locale.ROOT)
        val path = l.substringBefore('?')
        when {
            l.contains("m3u8") -> {
                tries.add(u to MimeTypes.APPLICATION_M3U8)
                if (path.endsWith(".m3u8") && l.contains("/live/")) {
                    tries.add(u.replace(".m3u8", ".ts", ignoreCase = true) to MimeTypes.VIDEO_MP2T)
                }
            }
            path.endsWith(".mpd") -> tries.add(u to MimeTypes.APPLICATION_MPD)
            path.endsWith(".ts") -> tries.add(u to MimeTypes.VIDEO_MP2T)
            path.substringAfterLast('/').contains('.') -> tries.add(u to null)
            else -> {
                tries.add(u to MimeTypes.VIDEO_MP2T)
                tries.add(u to MimeTypes.APPLICATION_M3U8)
                tries.add(u to null)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startPlayer()
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    private fun startPlayer() {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("VLC/3.0.20 LibVLC/3.0.20")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)
        val extractors = DefaultExtractorsFactory().setTsExtractorFlags(
            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
        )
        val p = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(http, extractors))
            .setSeekBackIncrementMs(10000)
            .setSeekForwardIncrementMs(10000)
            .build()
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                nextTry(error)
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) finish()
            }
        })
        pv.player = p
        player = p
        load(startMs)
    }

    private fun load(pos: Long) {
        val p = player ?: return
        val (u, mime) = tries[idx]
        val item = MediaItem.Builder().setUri(u).apply { if (mime != null) setMimeType(mime) }.build()
        p.setMediaItem(item, if (pos > 0) pos else C.TIME_UNSET)
        p.prepare()
        p.playWhenReady = true
    }

    private fun nextTry(e: PlaybackException) {
        if (idx + 1 < tries.size) {
            idx++
            load(startMs)
        } else {
            Toast.makeText(
                this,
                "Não foi possível reproduzir (${e.errorCodeName}). Tente o botão Externo.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun capture() {
        val p = player ?: return
        lastPos = p.currentPosition
        lastDur = if (p.duration > 0 && !p.isCurrentMediaItemLive) p.duration else 0L
        if (lastDur > 0 && lastPos > 0) startMs = lastPos
    }

    private fun releasePlayer() {
        capture()
        player?.release()
        player = null
    }

    override fun finish() {
        capture()
        setResult(RESULT_OK, Intent().putExtra("pos", lastPos).putExtra("dur", lastDur))
        super.finish()
    }

    // Seleção de faixa de áudio ou legenda
    private fun pick(type: Int, title: String) {
        val p = player ?: return
        val names = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        if (type == C.TRACK_TYPE_TEXT) {
            names.add("Desativar")
            actions.add {
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(type, true).build()
            }
        }
        for (g in p.currentTracks.groups) {
            if (g.type != type) continue
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                names.add(label(f, names.size + 1) + if (g.isTrackSelected(i)) "  ✓" else "")
                actions.add {
                    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(type, false)
                        .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                        .build()
                }
            }
        }
        if (names.isEmpty() || (type == C.TRACK_TYPE_TEXT && names.size == 1)) {
            Toast.makeText(this, "Nenhuma faixa disponível", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(names.toTypedArray()) { _, which -> actions[which]() }
            .show()
    }

    private fun label(f: Format, n: Int): String {
        val lang = f.language?.takeIf { it != "und" }?.let { Locale(it).displayLanguage }
        val base = f.label ?: lang ?: "Faixa $n"
        val ch = if (f.channelCount > 0) " (${f.channelCount}ch)" else ""
        return if (f.sampleMimeType?.startsWith("audio") == true) base + ch else base
    }

    private fun external() {
        player?.pause()
        try {
            val v = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(origUrl), "video/*")
            startActivity(Intent.createChooser(v, "Abrir com"))
        } catch (e: Exception) {
            Toast.makeText(this, "Nenhum player externo encontrado", Toast.LENGTH_LONG).show()
        }
    }
}
