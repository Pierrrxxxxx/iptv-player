package com.example.iptvplayer

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureFullscreen()
        val storage = PlaylistStorage(applicationContext)

        setContent {
            IptvTheme {
                IptvApp(storage = storage)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    private fun configureFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attributes = window.attributes
            attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attributes
        }
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

private val IptvColorScheme = darkColorScheme(
    primary = IptvColors.Accent,
    onPrimary = IptvColors.AccentOn,
    primaryContainer = IptvColors.NavActiveBg,
    onPrimaryContainer = IptvColors.NavActiveText,
    secondary = IptvColors.Accent,
    onSecondary = IptvColors.AccentOn,
    secondaryContainer = IptvColors.NavActiveBg,
    onSecondaryContainer = IptvColors.NavActiveText,
    tertiary = IptvColors.Accent,
    onTertiary = IptvColors.AccentOn,
    background = IptvColors.Background,
    onBackground = IptvColors.TextPrimary,
    surface = IptvColors.Surface,
    onSurface = IptvColors.TextPrimary,
    surfaceVariant = IptvColors.SurfaceHigh,
    onSurfaceVariant = IptvColors.TextMuted,
    inverseSurface = IptvColors.TextPrimary,
    inverseOnSurface = IptvColors.FocusText,
    error = IptvColors.Error,
    onError = Color(0xFF450A0A),
    border = IptvColors.Accent,
    borderVariant = IptvColors.Outline,
)

@Composable
fun IptvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IptvColorScheme,
        content = content,
    )
}
