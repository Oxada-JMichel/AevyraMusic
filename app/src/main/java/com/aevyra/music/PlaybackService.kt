package com.aevyra.music

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("music", MODE_PRIVATE) }
    private var tts: TextToSpeech? = null
    private var voiceReady = false
    private var duckedVolume: Float? = null
    private var nextSpeech = 0L
    private var lastInterval = -1
    private var tickCount = 0
    private val restoreVolume = Runnable { duckedVolume?.let { player.volume = it }; duckedVolume = null }
    private val ticker = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val deadline = prefs.getLong("sleep_deadline",0)
            if (deadline > 0 && now >= deadline) {
                prefs.edit().remove("sleep_deadline").apply(); player.pause()
            }
            val interval = prefs.getInt("clock_minutes",0)
            if (interval != lastInterval || !player.isPlaying) { lastInterval = interval; nextSpeech = now + interval * 60_000L }
            if (interval > 0 && player.isPlaying && now >= nextSpeech) {
                nextSpeech = now + interval * 60_000L
                if (voiceReady && duckedVolume == null) announce()
            }
            if (++tickCount % 5 == 0 && player.mediaItemCount > 0) save()
            handler.postDelayed(this,1000)
        }
    }
    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),true)
            setHandleAudioBecomingNoisy(true)
        }
        restore()
        val launch = PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this,player).setSessionActivity(launch).setCallback(object : MediaSession.Callback {
            override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> {
                val resolved = mediaItems.mapNotNull { item ->
                    val uri = item.localConfiguration?.uri ?: item.requestMetadata.mediaUri ?: android.net.Uri.parse(item.mediaId)
                    if (uri.scheme == "content") item.buildUpon().setUri(uri).build() else null
                }
                return Futures.immediateFuture(resolved)
            }
        }).build()
        player.addListener(object: Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { save() }
            override fun onIsPlayingChanged(isPlaying: Boolean) { save() }
        })
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                val locale = Locale("es","PE")
                val result = engine?.setLanguage(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
                val fallback = if (result < 0) engine?.setLanguage(Locale("es","ES")) ?: result else result
                // Offline voices only; do not send text to a network voice.
                val voice = engine?.voices?.firstOrNull { it.locale.language == "es" && !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() }
                voiceReady = fallback >= 0 && voice != null && engine?.setVoice(voice) == TextToSpeech.SUCCESS
                prefs.edit().putBoolean("clock_voice_ready",voiceReady).apply()
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { handler.post { restoreVolume.run() } }
            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) { handler.post { restoreVolume.run() } }
        })
        handler.post(ticker)
    }
    private fun announce() {
        val engine = tts ?: return
        duckedVolume = player.volume; player.volume = player.volume * 0.25f
        val hour = SimpleDateFormat("HH:mm",Locale("es","PE")).format(Date())
        val args = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,prefs.getFloat("clock_volume",0.8f)) }
        val result = engine.speak("Son las $hour",TextToSpeech.QUEUE_FLUSH,args,"clock")
        handler.removeCallbacks(restoreVolume)
        if (result == TextToSpeech.ERROR) restoreVolume.run() else handler.postDelayed(restoreVolume,12_000)
    }
    private fun save() {
        val array = JSONArray()
        for (i in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(i)
            array.put(JSONObject().put("uri",item.mediaId).put("title",item.mediaMetadata.title?.toString().orEmpty()).put("artist",item.mediaMetadata.artist?.toString().orEmpty()))
        }
        prefs.edit().putString("queue",array.toString()).putInt("index",player.currentMediaItemIndex).putLong("position",player.currentPosition.coerceAtLeast(0)).putInt("repeat",player.repeatMode).putBoolean("shuffle",player.shuffleModeEnabled).putFloat("speed",player.playbackParameters.speed).apply()
    }
    private fun restore() {
        runCatching {
            val arr = JSONArray(prefs.getString("queue","[]") ?: "[]")
            val items = (0 until arr.length()).map { arr.getJSONObject(it) }.map { Song(it.getString("uri"),it.optString("title"),it.optString("artist")).item() }
            if (items.isNotEmpty()) {
                player.setMediaItems(items,prefs.getInt("index",0).coerceIn(items.indices),prefs.getLong("position",0).coerceAtLeast(0))
                player.repeatMode = prefs.getInt("repeat",Player.REPEAT_MODE_OFF).coerceIn(0,2)
                player.shuffleModeEnabled = prefs.getBoolean("shuffle",false)
                player.setPlaybackSpeed(prefs.getFloat("speed",1f).coerceIn(0.5f,2f))
                player.prepare()
            }
        }
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null); save(); tts?.stop(); tts?.shutdown(); tts = null
        session?.release(); session = null; player.release(); super.onDestroy()
    }
}
