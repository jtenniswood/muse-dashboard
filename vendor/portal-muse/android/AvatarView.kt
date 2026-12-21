package com.portalmuse.gadget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import java.io.File
import java.io.IOException

private const val TAG = "PortalMuse"

/** Adapted for the round dashboard portrait. Keep the last frame during tab changes. */
@SuppressLint("ViewConstructor")
class AvatarView(context: Context) : FrameLayout(context) {
    private var video: TextureView? = null
    private var previous: TextureView? = null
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

    init { visibility = View.GONE }

    fun reload() {
        clearLayers()
        files = AvatarStore.current(context)
        visibility = if (files?.idle == null) View.GONE else View.VISIBLE
        idleLoops = 0
        remaining.clear()
        apply()
    }

    private fun apply() {
        if (!active || !isAttachedToWindow) return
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
        // Keep the previous texture with its original crop. A new surface never contains
        // pixels from the preceding clip, even when the two videos have different sizes.
        release()
        video?.let { old ->
            old.animate().cancel()
            if (old.alpha > .5f) {
                previous?.let { removeView(it) }
                old.alpha = 1f
                previous = old
            } else removeView(old)
        }
        val layer = TextureView(context)
        video = layer
        // A fully transparent TextureView can skip frame callbacks on Android 10.
        layer.alpha = .005f
        layer.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            private var shown = false

            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                if (layer !== video) return
                val target = Surface(texture)
                surface = target
                prepare(file, target, layer)
            }

            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
                if (shown || video !== layer || !ready) return
                val mp = player ?: return
                if (!crop(layer, mp.videoWidth, mp.videoHeight)) return
                shown = true
                layer.animate().alpha(1f).setDuration(180).withEndAction {
                    if (video === layer) {
                        previous?.let { removeView(it) }
                        previous = null
                    }
                }.start()
            }

            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                if (video === layer && ready) player?.let { crop(layer, it.videoWidth, it.videoHeight) }
            }

            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                if (video === layer) release()
                return true
            }
        }
        addView(layer, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun prepare(file: File, target: Surface, layer: TextureView) {
        val created = MediaPlayer()
        player = created
        playing = file
        try {
            created.setDataSource(file.path)
            created.setSurface(target)
            created.setOnCompletionListener(::nextClip)
            created.setVolume(0f, 0f)
            created.setOnVideoSizeChangedListener { mp, w, h -> if (mp === player) crop(layer, w, h) }
            created.setOnPreparedListener {
                if (it === player) {
                    crop(layer, it.videoWidth, it.videoHeight)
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
    private fun crop(video: TextureView, width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0 || video.width == 0 || video.height == 0) return false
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
        return true
    }

    private fun release() {
        ready = false
        player?.release()
        player = null
        surface?.release()
        surface = null
        playing = null
    }

    private fun clearLayers() {
        release()
        video?.animate()?.cancel()
        video = null
        previous = null
        removeAllViews()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (active) apply()
    }

    override fun onDetachedFromWindow() {
        clearLayers()
        super.onDetachedFromWindow()
    }
}
