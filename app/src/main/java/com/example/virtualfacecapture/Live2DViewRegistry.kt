package com.example.virtualfacecapture

import android.opengl.GLSurfaceView
import android.view.ViewGroup
import java.lang.ref.WeakReference

/**
 * Owns the single Live2D surface while it is moved between the Activity and
 * the floating WindowManager host. The native Cubism renderer is never
 * instantiated a second time.
 */
object Live2DViewRegistry {
    private var surfaceRef: WeakReference<GLSurfaceView>? = null
    private var originalParentRef: WeakReference<ViewGroup>? = null

    fun register(view: GLSurfaceView) {
        surfaceRef = WeakReference(view)
    }

    fun current(): GLSurfaceView? = surfaceRef?.get()

    fun moveToOverlay(): GLSurfaceView? {
        val view = current() ?: return null
        val parent = view.parent as? ViewGroup ?: return view
        originalParentRef = WeakReference(parent)
        parent.removeView(view)
        return view
    }

    fun restoreToActivity() {
        val view = current() ?: return
        val parent = originalParentRef?.get() ?: return
        (view.parent as? ViewGroup)?.removeView(view)
        if (view.parent == null) {
            parent.addView(
                view,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        originalParentRef = null
    }

    fun isHostedInOverlay(): Boolean {
        val view = current() ?: return false
        return view.parent !is ViewGroup || originalParentRef?.get() != null
    }
}
