package com.galaxyrio.gracelauncher.ui.components

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.util.Log
import android.view.BlurRegion
import android.view.RoundedRectBlurRegion
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi

/** Each layer has its own region list. A submission replaces all regions on that surface. */
@RequiresApi(37)
internal abstract class RegionBlurSurface(context: Context, order: Int) : SurfaceView(context),
    SurfaceHolder.Callback, ViewTreeObserver.OnPreDrawListener {
    private var regionsRejected = false
    private var refresh = true

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        compositionOrder = order
        holder.setFormat(PixelFormat.TRANSLUCENT)
        holder.addCallback(this)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(this)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(this)
        submitRegions(emptyList())
        super.onDetachedFromWindow()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        regionsRejected = false
        refresh = true
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        refresh = true
        val canvas = holder.lockCanvas() ?: return
        try { canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR) }
        finally { holder.unlockCanvasAndPost(canvas) }
        invalidate()
    }

    protected fun submitRegions(regions: List<BlurRegion>) {
        try {
            setBlurRegions(regions)
        } catch (error: RuntimeException) {
            // Preserve the ordinary background and avoid retrying on every frame.
            if (!regionsRejected) Log.w("RegionBlurSurface", "Unable to apply blur regions", error)
            regionsRejected = true
        }
    }

    final override fun onPreDraw(): Boolean {
        if (!regionsRejected && holder.surface.isValid && width > 0 && height > 0) {
            updateRegions(refresh)
            refresh = false
        }
        return true
    }

    protected abstract fun updateRegions(refresh: Boolean)
}

/** Behind both the notification/stack surface (-2) and the launcher's foreground window. */
@RequiresApi(37)
internal class WallpaperBlurSurface(context: Context) : RegionBlurSurface(context, order = -3) {
    private var submittedRadius = 0
    var radiusPx = 0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun updateRegions(refresh: Boolean) {
        if (!refresh && submittedRadius == radiusPx) return
        submittedRadius = radiusPx
        if (radiusPx == 0) {
            submitRegions(emptyList())
            return
        }
        submitRegions(listOf(RoundedRectBlurRegion().apply {
            setBounds(RectF(0f, 0f, width.toFloat(), height.toFloat()))
            setCornerRadii(0f)
            blurRadius = radiusPx.toFloat()
            alpha = 1f
        }))
    }
}
