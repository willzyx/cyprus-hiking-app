package io.github.willzyx.cyprushiking.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import io.github.willzyx.cyprushiking.geo.Elevation

/** Colors from the websites. */
object AppColors {
    val PanelBg = Color(0xEB14161A)
    val PanelText = Color(0xFFF2F2F2)
    val Hint = Color(0xFF9E9E9E)
    val Divider = Color(0x1FFFFFFF)
    val OnTrail = Color(0xFF81C784)
    val Distance = Color(0xFF4FC3F7)
    val Status = Color(0xFFFFB74D)
    val Inside = Color(0xFFFF5252)
    val Blue = Color(0xFF1976D2)
    val Inactive = Color(0xFF546E7A)
    val Done = Color(0xFF7B1FA2)
    val Todo = Color(0xFFEF6C00)
    val TodoDark = Color(0xFFBF360C)
    val Prohibited = Color(0xFFD32F2F)
    val Restricted = Color(0xFFFFD600)
    val OnSurface = Color(0xFF1D1B20)
    val OnSurfaceVariant = Color(0xFF49454F)
    val Outline = Color(0xFF79747E)
    val ElevationBrush = Brush.horizontalGradient(Elevation.PALETTE.map { Color(android.graphics.Color.parseColor(it)) })
}
