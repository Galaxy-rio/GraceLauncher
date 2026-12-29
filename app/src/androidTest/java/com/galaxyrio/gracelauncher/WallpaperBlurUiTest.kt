package com.galaxyrio.gracelauncher

import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.view.RoundedRectBlurRegion
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.allViews
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.AppStackAppearance
import com.galaxyrio.gracelauncher.data.ShortcutsFoldersSettings
import com.galaxyrio.gracelauncher.ui.components.*
import com.galaxyrio.gracelauncher.ui.theme.WallpaperBlur
import com.galaxyrio.gracelauncher.ui.theme.WallpaperBlurMode
import com.galaxyrio.gracelauncher.ui.theme.rememberWallpaperBlurMode
import com.galaxyrio.gracelauncher.ui.theme.wallpaperBlurMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 37)
class WallpaperBlurUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun regionsTrackRadiusAndSizeAndAreReleasedWhenSwitchingBackToWindowBlur() {
        var windowEnabled by mutableStateOf(true)
        var radius by mutableStateOf(12.dp)
        var fraction by mutableFloatStateOf(1f)
        lateinit var root: View
        fun surface() = root.allViews.filterIsInstance<WallpaperBlurSurface>().singleOrNull()
        compose.setContent {
            root = LocalView.current.rootView
            Box(Modifier.fillMaxSize(fraction)) {
                val mode = wallpaperBlurMode(Build.VERSION.SDK_INT, windowEnabled, regionsAllowed = true)
                WallpaperBlur(radius, Modifier.matchParentSize(), mode)
            }
        }
        compose.runOnIdle {
            assertNull(surface())
            windowEnabled = false
        }
        compose.waitUntil(5_000) { compose.runOnUiThread { surface()?.blurRegions?.size == 1 } }
        val host = compose.runOnIdle { requireNotNull(surface()) }
        val initialWidth = compose.runOnIdle {
            assertEquals(-3, host.compositionOrder)
            assertEquals(RectF(0f, 0f, host.width.toFloat(), host.height.toFloat()),
                (host.blurRegions.single() as RoundedRectBlurRegion).bounds)
            radius = 0.dp
            host.width
        }
        compose.waitUntil(5_000) { compose.runOnUiThread { host.blurRegions.isEmpty() } }
        compose.runOnIdle { radius = 300.dp }
        compose.waitUntil(5_000) { compose.runOnUiThread { host.blurRegions.singleOrNull()?.blurRadius == 150f } }
        compose.runOnIdle { fraction = 0.5f }
        compose.waitUntil(5_000) {
            compose.runOnUiThread {
                val region = host.blurRegions.singleOrNull() as? RoundedRectBlurRegion
                host.width < initialWidth && region?.bounds == RectF(0f, 0f, host.width.toFloat(), host.height.toFloat())
            }
        }
        compose.runOnIdle {
            assertSame(host, surface())
            windowEnabled = true
        }
        compose.runOnIdle {
            assertNull(surface())
            assertFalse(host.isAttachedToWindow)
            assertTrue(host.blurRegions.isEmpty())
        }
    }

    @Test fun wallpaperAndLocalRegionsAreIndependent() {
        var showStack by mutableStateOf(true)
        var scene: NotificationShadeBlur? = null
        lateinit var root: View
        compose.setContent {
            root = LocalView.current.rootView
            val local = rememberNotificationShadeBlur(ShortcutsFoldersSettings(), visible = showStack,
                stack = AppStackAppearance(blurBackground = true))
            SideEffect { scene = local }
            Box(Modifier.fillMaxSize()) {
                WallpaperBlur(8.dp, Modifier.matchParentSize(), WallpaperBlurMode.Regions)
                NotificationShadeBlurSurface(local, Modifier.matchParentSize())
                CompositionLocalProvider(LocalNotificationShadeBlur provides local) {
                    Box(Modifier.fillMaxSize(.5f).notificationShadeBlur(RectangleShape, radius = 16.dp))
                }
            }
        }
        fun wallpaper() = root.allViews.filterIsInstance<WallpaperBlurSurface>().single()
        compose.waitUntil(5_000) {
            compose.runOnUiThread {
                (scene?.host as? SurfaceView)?.blurRegions?.size == 1 && wallpaper().blurRegions.size == 1
            }
        }
        val host = compose.runOnIdle {
            val local = scene?.host as SurfaceView
            assertTrue(wallpaper().compositionOrder < local.compositionOrder)
            assertTrue(wallpaper().blurRegions.single().blurRadius < local.blurRegions.single().blurRadius)
            showStack = false
            wallpaper()
        }
        compose.runOnIdle {
            assertNull(scene)
            assertSame(host, wallpaper())
            assertEquals(1, host.blurRegions.size)
        }
    }

    @Test fun windowIsPreferredAndFallbackBlursTheEntireStripedBackdrop() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val manager = instrumentation.targetContext.getSystemService(WindowManager::class.java)
        org.junit.Assume.assumeTrue(manager.isCrossWindowBlurEnabled)
        var radius by mutableStateOf(0.dp)
        lateinit var backdrop: SurfaceView
        compose.setContent {
            val preferred = rememberWallpaperBlurMode()
            SideEffect { assertEquals(WallpaperBlurMode.Window, preferred) }
            Box(Modifier.fillMaxSize()) {
                AndroidView(factory = { context -> SurfaceView(context).apply {
                    compositionOrder = -4
                    backdrop = this
                } }, modifier = Modifier.matchParentSize())
                WallpaperBlur(radius, Modifier.matchParentSize(), rememberWallpaperBlurMode(windowEnabled = false))
            }
        }
        compose.waitUntil(5_000) { compose.runOnUiThread { backdrop.holder.surface.isValid } }
        val origin = IntArray(2)
        compose.runOnIdle {
            backdrop.getLocationOnScreen(origin)
            val canvas = requireNotNull(backdrop.holder.lockCanvas())
            try {
                canvas.drawColor(Color.WHITE)
                val ink = Paint().apply { color = Color.BLACK }
                for (x in 0 until canvas.width step 8) canvas.drawRect(x.toFloat(), 0f, x + 4f, canvas.height.toFloat(), ink)
            } finally { backdrop.holder.unlockCanvasAndPost(canvas) }
        }
        fun matches(blurred: Boolean): Boolean {
            val image = instrumentation.uiAutomation.takeScreenshot() ?: return false
            try {
                return listOf(0.1f, 0.5f, 0.9f).all { fraction ->
                    val left = origin[0] + (backdrop.width * fraction).toInt() - 12
                    val y = origin[1] + (backdrop.height * fraction).toInt()
                    val samples = (left until left + 24).map { Color.red(image.getPixel(it, y)) }
                    val contrast = samples.max() - samples.min()
                    if (blurred) contrast < 70 && samples.average() in 60.0..195.0 else contrast > 180
                }
            } finally { image.recycle() }
        }
        compose.waitUntil(5_000) { matches(blurred = false) }
        compose.runOnIdle { radius = 16.dp }
        compose.waitUntil(5_000) { matches(blurred = true) }
        compose.runOnIdle { radius = 0.dp }
        compose.waitUntil(5_000) { matches(blurred = false) }
    }
}
