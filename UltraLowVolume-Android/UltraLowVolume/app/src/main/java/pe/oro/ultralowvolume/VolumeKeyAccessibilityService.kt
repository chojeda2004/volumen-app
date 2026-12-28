package pe.oro.ultralowvolume

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Captures only the physical volume keys and shows the app's own volume panel.
 * It does not request access to screen contents or other app interactions.
 */
class VolumeKeyAccessibilityService : AccessibilityService() {

    private lateinit var audioManager: AudioManager
    private lateinit var windowManager: WindowManager

    private val handler = Handler(Looper.getMainLooper())
    private var overlayView: VolumeOverlayView? = null
    private var pendingPercent: Int? = null

    private val applyPendingVolume = Runnable {
        val value = pendingPercent ?: return@Runnable
        pendingPercent = null
        VirtualVolumeController.apply(this, audioManager, value)
    }

    private val hideOverlayRunnable = Runnable {
        removeOverlay()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        audioManager = getSystemService(AudioManager::class.java)
        windowManager = getSystemService(WindowManager::class.java)

        // Keep the filtering request explicit even if the service is reconnected.
        serviceInfo = serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP &&
            event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN
        ) {
            return false
        }

        // Consume both DOWN and UP, otherwise Android may also open its own panel.
        if (event.action == KeyEvent.ACTION_DOWN) {
            val current = pendingPercent ?: VirtualVolumeController.currentPercent(this, audioManager)
            val step = if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) 2 else -2
            val next = (current + step).coerceIn(0, 100)

            if (next != current) {
                queueVolumeApply(next)
                showOverlay(next)
            } else {
                showOverlay(current)
            }
        }
        return true
    }

    private fun queueVolumeApply(percent: Int) {
        pendingPercent = percent
        handler.removeCallbacks(applyPendingVolume)
        handler.postDelayed(applyPendingVolume, 70L)
    }

    private fun showOverlay(percent: Int) {
        handler.removeCallbacks(hideOverlayRunnable)

        val existing = overlayView
        if (existing != null) {
            existing.setPercent(percent)
            handler.postDelayed(hideOverlayRunnable, 2200L)
            return
        }

        val view = VolumeOverlayView(
            context = this,
            initialPercent = percent,
            onPercentChanged = { value ->
                queueVolumeApply(value)
                handler.removeCallbacks(hideOverlayRunnable)
                handler.postDelayed(hideOverlayRunnable, 2200L)
            },
            onInteraction = {
                handler.removeCallbacks(hideOverlayRunnable)
                handler.postDelayed(hideOverlayRunnable, 2200L)
            }
        )

        val params = WindowManager.LayoutParams(
            dp(92),
            dp(270),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dp(10)
        }

        runCatching {
            windowManager.addView(view, params)
            overlayView = view
            handler.postDelayed(hideOverlayRunnable, 2200L)
        }.onFailure {
            overlayView = null
        }
    }

    private fun removeOverlay() {
        handler.removeCallbacks(hideOverlayRunnable)
        val view = overlayView ?: return
        runCatching { windowManager.removeView(view) }
        overlayView = null
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No window content is requested or read.
    }

    override fun onInterrupt() {
        removeOverlay()
    }

    override fun onDestroy() {
        handler.removeCallbacks(applyPendingVolume)
        handler.removeCallbacks(hideOverlayRunnable)
        removeOverlay()
        super.onDestroy()
    }
}
