package com.velasmart.deckramobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle

/**
 * Mantém uma MediaSession Android real para o conteúdo reproduzido no PC.
 *
 * A posição e os metadados vêm do estado s.midia enviado pelo DECKRA Desktop.
 * Os callbacks retornam ao MainActivity, que encaminha os comandos pelo WebSocket existente.
 */
class DeckraMediaService : Service() {

    companion object {
        const val ACTION_UPDATE = "com.velasmart.deckramobile.media.UPDATE"
        const val ACTION_COMMAND = "com.velasmart.deckramobile.media.COMMAND"
        const val ACTION_REMOTE_COMMAND = "com.velasmart.deckramobile.media.REMOTE_COMMAND"

        const val EXTRA_COMMAND = "command"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_APP = "app"
        const val EXTRA_DURATION_MS = "duration_ms"
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_PLAYING = "playing"
        const val EXTRA_SEEKABLE = "seekable"
        const val EXTRA_ARTWORK = "artwork"

        private const val CHANNEL_ID = "deckra_pc_media"
        private const val CHANNEL_NAME = "Player do DECKRA"
        private const val NOTIFICATION_ID = 1301
    }

    private lateinit var session: MediaSessionCompat
    private var foreground = false
    private var title = "Nada tocando agora"
    private var artist = ""
    private var app = "DECKRA"
    private var durationMs = 0L
    private var positionMs = 0L
    private var playing = false
    private var seekable = false
    private var artwork: Bitmap? = null
    private var artworkSignature = ""
    private var lastNotificationSignature = ""

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        session = MediaSessionCompat(this, "DECKRA-PC-Media").apply {
            setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            setSessionActivity(
                PendingIntent.getActivity(
                    this@DeckraMediaService,
                    1301,
                    Intent(this@DeckraMediaService, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    pendingIntentFlags()
                )
            )
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = sendRemoteCommand("tocar")
                override fun onPause() = sendRemoteCommand("tocar")
                override fun onSkipToNext() = sendRemoteCommand("proxima")
                override fun onSkipToPrevious() = sendRemoteCommand("anterior")
                override fun onSeekTo(pos: Long) = sendRemoteSeek(pos)
            })
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_UPDATE -> applyMediaState(intent)
            ACTION_COMMAND -> {
                intent.getStringExtra(EXTRA_COMMAND)?.takeIf { it.isNotBlank() }?.let(::sendRemoteCommand)
            }
        }
        return START_NOT_STICKY
    }

    private fun applyMediaState(intent: Intent) {
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Nada tocando agora" }
        artist = intent.getStringExtra(EXTRA_ARTIST).orEmpty()
        app = intent.getStringExtra(EXTRA_APP).orEmpty().ifBlank { "DECKRA" }
        durationMs = intent.getLongExtra(EXTRA_DURATION_MS, 0L).coerceAtLeast(0L)
        positionMs = intent.getLongExtra(EXTRA_POSITION_MS, 0L).coerceAtLeast(0L)
            .let { if (durationMs > 0L) it.coerceAtMost(durationMs) else it }
        playing = intent.getBooleanExtra(EXTRA_PLAYING, false)
        seekable = intent.getBooleanExtra(EXTRA_SEEKABLE, false) && durationMs > 0L

        val artworkBytes = intent.getByteArrayExtra(EXTRA_ARTWORK)
        val nextArtworkSignature = artworkBytes?.contentHashCode()?.toString().orEmpty()
        if (nextArtworkSignature != artworkSignature) {
            artwork = artworkBytes?.let { bytes ->
                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            }
            artworkSignature = nextArtworkSignature
        }

        val signature = listOf(title, artist, app, durationMs, playing, seekable, artworkSignature).joinToString("|")
        val notificationChanged = signature != lastNotificationSignature
        if (notificationChanged) {
            val metadata = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist.ifBlank { app })
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, app)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, artist.ifBlank { app })
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)
            artwork?.let { bitmap ->
                metadata
                    .putBitmap(MediaMetadataCompat.METADATA_KEY_ART, bitmap)
                    .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bitmap)
            }
            session.setMetadata(metadata.build())
            lastNotificationSignature = signature
        }

        var actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
        if (seekable) actions = actions or PlaybackStateCompat.ACTION_SEEK_TO

        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(
                    if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                    positionMs,
                    if (playing) 1.0f else 0.0f,
                    SystemClock.elapsedRealtime()
                )
                .build()
        )
        session.isActive = true

        val notification = buildNotification()
        if (!foreground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foreground = true
        } else if (notificationChanged) {
            // O estado da MediaSession já atualiza a barra de progresso; a notificação só
            // precisa ser redesenhada quando metadados ou o botão Play/Pause mudam.
            runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            1302,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            pendingIntentFlags()
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(artist.ifBlank { if (title == "Nada tocando agora") "Conectado ao PC" else app })
            .setSubText(app)
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(false)
            .setLocalOnly(true)
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_media_previous,
                    "Anterior",
                    commandPendingIntent("anterior", 1303)
                ).build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (playing) "Pausar" else "Reproduzir",
                    commandPendingIntent("tocar", 1304)
                ).build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_media_next,
                    "Próxima",
                    commandPendingIntent("proxima", 1305)
                ).build()
            )
            .setStyle(
                MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )

        val currentArtwork = artwork
        if (currentArtwork != null) builder.setLargeIcon(currentArtwork)
        return builder.build()
    }

    private fun commandPendingIntent(command: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, DeckraMediaService::class.java)
            .setAction(ACTION_COMMAND)
            .putExtra(EXTRA_COMMAND, command)
        return PendingIntent.getService(this, requestCode, intent, pendingIntentFlags())
    }

    private fun pendingIntentFlags(): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun sendRemoteCommand(command: String) {
        sendBroadcast(
            Intent(ACTION_REMOTE_COMMAND)
                .setPackage(packageName)
                .putExtra(EXTRA_COMMAND, command)
        )
    }

    private fun sendRemoteSeek(position: Long) {
        sendBroadcast(
            Intent(ACTION_REMOTE_COMMAND)
                .setPackage(packageName)
                .putExtra(EXTRA_COMMAND, "buscar")
                .putExtra(EXTRA_POSITION_MS, position.coerceAtLeast(0L))
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW).apply {
                description = "Controles de reprodução do DECKRA no PC"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        if (::session.isInitialized) {
            session.isActive = false
            session.release()
        }
        if (foreground) stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
