package com.example.videoplayer

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import com.example.R

object PipHelper {
    const val ACTION_PIP_MEDIA_CONTROL = "com.example.videoplayer.action.PIP_MEDIA_CONTROL"
    const val EXTRA_PIP_CONTROL_TYPE = "control_type"

    const val CONTROL_TYPE_PLAY_PAUSE = 1
    const val CONTROL_TYPE_STOP = 2
    const val CONTROL_TYPE_SEEK_BACK = 3

    fun isPipSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun buildPictureInPictureParams(
        context: Context,
        sourceRectHint: Rect?,
        state: VideoPlayerUiState
    ): PictureInPictureParams {
        val (num, den) = VideoPipPolicy.clampPipAspectRatio(
            videoWidth = state.videoWidth,
            videoHeight = state.videoHeight,
            aspectRatioHint = state.activeVideo?.aspectRatioHint ?: "16:9"
        )
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(num, den))
            .setActions(buildRemoteActions(context, isPlaying = state.isPlaying))

        if (sourceRectHint != null && sourceRectHint.width() > 0 && sourceRectHint.height() > 0) {
            builder.setSourceRectHint(sourceRectHint)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(state.canAutoEnterPip)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildRemoteActions(
        context: Context,
        isPlaying: Boolean
    ): List<RemoteAction> {
        fun pendingAction(controlType: Int): PendingIntent {
            val intent = Intent(ACTION_PIP_MEDIA_CONTROL).apply {
                setPackage(context.packageName)
                putExtra(EXTRA_PIP_CONTROL_TYPE, controlType)
            }
            return PendingIntent.getBroadcast(
                context,
                controlType,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val seekBackAction = RemoteAction(
            Icon.createWithResource(context, android.R.drawable.ic_media_rew),
            "Rewind 10s",
            "Rewind video 10 seconds",
            pendingAction(CONTROL_TYPE_SEEK_BACK)
        )

        val playPauseIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val playPauseLabel = if (isPlaying) "Pause" else "Play"
        val playPauseAction = RemoteAction(
            Icon.createWithResource(context, playPauseIcon),
            playPauseLabel,
            context.getString(R.string.video_player_play_pause_cd),
            pendingAction(CONTROL_TYPE_PLAY_PAUSE)
        )

        val stopAction = RemoteAction(
            Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
            "Stop",
            context.getString(R.string.video_player_stop_cd),
            pendingAction(CONTROL_TYPE_STOP)
        )

        return listOf(seekBackAction, playPauseAction, stopAction)
    }

    fun updatePipParamsIfSupported(
        activity: ComponentActivity?,
        sourceRectHint: Rect?,
        state: VideoPlayerUiState
    ) {
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!isPipSupported(activity) || activity.isDestroyed) return
        runCatching {
            val params = buildPictureInPictureParams(activity, sourceRectHint, state)
            activity.setPictureInPictureParams(params)
        }
    }

    fun enterPipMode(
        activity: ComponentActivity?,
        sourceRectHint: Rect?,
        state: VideoPlayerUiState
    ): Boolean {
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!isPipSupported(activity) || activity.isDestroyed) return false
        if (activity.isInPictureInPictureMode) return true
        return runCatching {
            val params = buildPictureInPictureParams(activity, sourceRectHint, state)
            activity.enterPictureInPictureMode(params)
        }.getOrDefault(false)
    }
}

tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}
