package com.aitap.services.accessibility

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.aitap.domain.model.PillolaState
import timber.log.Timber

/**
 * Gestore della finestra overlay proprietaria ([WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY]).
 *
 * Mostra/nasconde l'[OverlayView] contenente Edge Glow + Pillola dinamica,
 * collegando un [LifecycleOwner] e [SavedStateRegistryOwner] dedicati richiesti da Compose.
 */
class OverlayWindowManager(
    private val context: Context
) {

    private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateRegistryController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateRegistryController.savedStateRegistry

        fun onCreate() {
            savedStateRegistryController.performAttach()
            savedStateRegistryController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun onDestroy() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
    }

    private fun getOverlayContext(): Context =
        AitapAccessibilityService.instance ?: context

    private fun getWindowManager(ctx: Context): WindowManager =
        ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var overlayView: AuroraGlowOverlayView? = null
    private var attachedContext: Context? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var isShowing = false

    /** Mostra l'overlay con lo stato iniziale della pillola. */
    fun show(initialState: PillolaState = PillolaState.Idle) {
        if (isShowing) {
            updateState(initialState)
            return
        }

        val ctx = getOverlayContext()
        val useAccessibilityOverlay = ctx is AitapAccessibilityService &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        if (!useAccessibilityOverlay && !Settings.canDrawOverlays(ctx)) {
            Timber.w("Overlay non mostrato: AccessibilityService e SYSTEM_ALERT_WINDOW non attivi")
            return
        }

        val params = WindowManager.LayoutParams().apply {
            type = if (useAccessibilityOverlay) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            format = PixelFormat.TRANSLUCENT
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
        }

        try {
            val owner = OverlayLifecycleOwner()
            val view = AuroraGlowOverlayView(ctx, initialState).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
            }
            owner.onCreate()
            getWindowManager(ctx).addView(view, params)
            overlayView = view
            attachedContext = ctx
            lifecycleOwner = owner
            isShowing = true
            Timber.d("Overlay mostrato: stato=$initialState, type=${params.type}")
        } catch (e: Exception) {
            Timber.e(e, "Impossibile mostrare overlay")
            lifecycleOwner?.onDestroy()
            lifecycleOwner = null
            overlayView = null
            attachedContext = null
            isShowing = false
        }
    }

    /** Aggiorna lo stato della pillola (colore e testo). */
    fun updateState(state: PillolaState) {
        overlayView?.updateState(state)
        Timber.d("Overlay stato aggiornato: $state")
    }

    /** Nasconde e rimuove l'overlay. */
    fun hide() {
        val view = overlayView
        val ctx = attachedContext
        if (view != null && ctx != null) {
            try {
                getWindowManager(ctx).removeView(view)
            } catch (e: Exception) {
                Timber.e(e, "Errore rimozione overlay")
            }
        }
        try {
            lifecycleOwner?.onDestroy()
        } catch (e: Exception) {
            Timber.e(e, "Errore distruzione lifecycle overlay")
        }
        lifecycleOwner = null
        overlayView = null
        attachedContext = null
        isShowing = false
        Timber.d("Overlay nascosto")
    }

    val isOverlayShowing: Boolean
        get() = isShowing
}
