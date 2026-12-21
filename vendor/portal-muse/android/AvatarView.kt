package com.portalmuse.gadget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File
import java.io.IOException

private const val TAG = "PortalMuse"

/** Adapted for the round dashboard portrait. Keep the last frame during tab changes. */
@SuppressLint("ViewConstructor")
class AvatarView(context: Context) : FrameLayout(context), TextureView.SurfaceTextureListener {


    private val still = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val video = TextureView(context).apply { alpha = 0f }
    private var files: AvatarFiles? = null
    private var surface: Surface? = null
    private var player: MediaPlayer? = null
    private var ready = false
    private var idleLoops = 0
    private var lastExpression: File? = null
    private val remaining = mutableListOf<File>()
    private var nextExpression = kotlin.random.Random.nextInt(1, 3)
    private var playing: File? = null
    var active = false
        set(value) {
            if (field == value) return
            field = value
            if (value) {
                if (files == null) reload() else apply()
            } else if (ready) {
                // Reusing the same player and texture avoids a still-to-video jump on tab switches.
                player?.pause()
            }
        }

    init {
        addView(still, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(video, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        video.surfaceTextureListener = this
        visibility = View.GONE
    }

    /** Reads the files again; the view hides when there is no avatar. */
    fun reload() {
        files = AvatarStore.current(context)
        val image = files?.takeIf { it.idle != null }?.image
        visibility = if (image == null) View.GONE else View.VISIBLE
        still.setImageBitmap(image?.let(::decode))
        release()
        idleLoops = 0
        remaining.clear()
        apply()
    }

    private fun decode(file: File) = BitmapFactory.Options().let { options ->
        options.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, options)
        var sample = 1
        while (maxOf(options.outWidth, options.outHeight) / sample > 1024) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        BitmapFactory.decodeFile(file.path, options)
    }

    private fun apply() {
        if (!active) return
        if (player != null) {
            if (ready) player?.start()
            return
        }
        play(files?.idle ?: return)
    }

    private fun nextClip(completed: MediaPlayer) {
        if (player !== completed) return
        val set = files ?: return
        val idle = set.idle ?: return
        if (playing == idle) idleLoops++
        if (set.expressions.isNotEmpty() && idleLoops >= nextExpression) {
            idleLoops = 0
            nextExpression = kotlin.random.Random.nextInt(1, 4)
            if (remaining.isEmpty()) {
                remaining.addAll(set.expressions.shuffled())
                if (remaining.size > 1 && remaining.last() == lastExpression) {
                    remaining.add(0, remaining.removeAt(remaining.lastIndex))
                }
            }
            val expression = remaining.removeAt(remaining.lastIndex)
            lastExpression = expression
            play(expression)
        } else if (playing != idle) {
            play(idle)
        } else if (active) {
            completed.start()
        }
    }

    private fun play(file: File) {
        val target = surface ?: return
        // Hold the last rendered frame until the next clip is ready, then blend the cut.
        if (video.isAvailable && video.alpha > 0f) video.bitmap?.let { still.setImageBitmap(it) }
        release()
        val created = MediaPlayer()
        player = created
        playing = file
        try {
            created.setDataSource(file.path)
            created.setSurface(target)
            created.setOnCompletionListener(::nextClip)
            created.setVolume(0f, 0f)
            created.setOnVideoSizeChangedListener { mp, width, height -> if (mp === player) crop(width, height) }
            created.setOnInfoListener { mp, what, _ ->
                if (mp === player && what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START)
                    video.animate().alpha(1f).setDuration(180).start()
                false
            }
            created.setOnPreparedListener {
                if (it === player) {
                    ready = true
                    if (active) it.start()
                }
            }
            created.setOnErrorListener { mp, what, extra ->
                Log.w(TAG, "avatar: unreadable video ($what, $extra)")
                if (mp === player) {
                    val retryIdle = playing != files?.idle
                    release()
                    if (retryIdle) apply()
                }
                true
            }
            created.prepareAsync()
        } catch (e: IOException) {
            Log.w(TAG, "avatar: unreadable video")
            release()
        } catch (e: IllegalStateException) {
            release()
        }
    }

    // The idle file is already a close-up. The stretch is full body, and the portrait
    // reactions have space above the head. Match the eyes at about 40% of the circle.
    private fun crop(width: Int, height: Int) {
        if (width <= 0 || height <= 0 || video.width == 0 || video.height == 0) return
        val (zoom, eyeLine) = when {
            playing?.name == "waking.mp4" -> 1.92f to .225f
            height > width * 1.4f -> 1.32f to .34f
            else -> 1.08f to .40f
        }
        val scale = zoom * maxOf(video.width / width.toFloat(), video.height / height.toFloat())
        val dx = (video.width - width * scale) / 2
        val dy = (video.height * .40f - height * scale * eyeLine)
            .coerceIn(video.height - height * scale, 0f)
        video.setTransform(Matrix().apply {
            setScale(width * scale / video.width, height * scale / video.height)
            postTranslate(dx, dy)
        })
    }

    private fun release() {
        ready = false
        video.animate().cancel()
        player?.release()
        player = null
        playing = null
        video.alpha = 0f
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        surface = Surface(texture)
        apply()
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }
}
