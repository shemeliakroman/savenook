package com.shemeliak.ytdownloader

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color

data class AppPalette(
    val id: String,
    val isLight: Boolean,
    val bg: Color,
    val card: Color,
    val cardBorder: Color,
    val inputBg: Color,
    val navBg: Color,
    val accent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val okGreen: Color,
    val kofiCoral: Color = Color(0xFFFF5E5B),
)

data class AppIconOption(
    val id: String,
    val aliasClass: String,
    val labelKey: String,
    val previewResId: Int,
)

object ThemeSystem {
    val STATIC_PALETTES: List<AppPalette> = listOf(
        AppPalette(
            id = "dark",
            isLight = false,
            bg = Color(0xFF141418),
            card = Color(0xFF1E1E24),
            cardBorder = Color(0xFF2B2B34),
            inputBg = Color(0xFF18181D),
            navBg = Color(0xFF19191F),
            accent = Color(0xFFE5383B),
            textPrimary = Color(0xFFF4F4F6),
            textMuted = Color(0xFF9A9AA6),
            okGreen = Color(0xFF2BA84A),
        ),
        AppPalette(
            id = "amoled",
            isLight = false,
            bg = Color(0xFF000000),
            card = Color(0xFF0E0E12),
            cardBorder = Color(0xFF1F1F28),
            inputBg = Color(0xFF09090C),
            navBg = Color(0xFF08080A),
            accent = Color(0xFFE5383B),
            textPrimary = Color(0xFFF8F8FA),
            textMuted = Color(0xFF9090A0),
            okGreen = Color(0xFF2ECC71),
        ),
        AppPalette(
            id = "light",
            isLight = true,
            bg = Color(0xFFF3F4F8),
            card = Color(0xFFFFFFFF),
            cardBorder = Color(0xFFD5D9E3),
            inputBg = Color(0xFFEBECEF),
            navBg = Color(0xFFFFFFFF),
            accent = Color(0xFFE5383B),
            textPrimary = Color(0xFF181820),
            textMuted = Color(0xFF606473),
            okGreen = Color(0xFF1E8E3E),
        ),
        AppPalette(
            id = "ocean",
            isLight = false,
            bg = Color(0xFF0C1524),
            card = Color(0xFF132035),
            cardBorder = Color(0xFF223552),
            inputBg = Color(0xFF0E1A2C),
            navBg = Color(0xFF101C30),
            accent = Color(0xFF38BDF8),
            textPrimary = Color(0xFFEDF4FF),
            textMuted = Color(0xFF8AA0BF),
            okGreen = Color(0xFF4ADE80),
        ),
        AppPalette(
            id = "emerald",
            isLight = false,
            bg = Color(0xFF0B1713),
            card = Color(0xFF12241D),
            cardBorder = Color(0xFF1E3A2F),
            inputBg = Color(0xFF0D1C16),
            navBg = Color(0xFF0F1F19),
            accent = Color(0xFF22C55E),
            textPrimary = Color(0xFFECFDF5),
            textMuted = Color(0xFF86AD9C),
            okGreen = Color(0xFF4ADE80),
        ),
        AppPalette(
            id = "violet",
            isLight = false,
            bg = Color(0xFF130E1F),
            card = Color(0xFF1D162E),
            cardBorder = Color(0xFF31264C),
            inputBg = Color(0xFF171126),
            navBg = Color(0xFF191329),
            accent = Color(0xFFA855F7),
            textPrimary = Color(0xFFF5F0FF),
            textMuted = Color(0xFF9C8FB8),
            okGreen = Color(0xFF4ADE80),
        ),
        AppPalette(
            id = "sunset",
            isLight = false,
            bg = Color(0xFF1A1110),
            card = Color(0xFF261816),
            cardBorder = Color(0xFF3D2723),
            inputBg = Color(0xFF1F1412),
            navBg = Color(0xFF211513),
            accent = Color(0xFFF97316),
            textPrimary = Color(0xFFFFF4EF),
            textMuted = Color(0xFFB09088),
            okGreen = Color(0xFF4ADE80),
        ),
    )

    fun resolvePalette(context: Context, themeId: String): AppPalette {
        if (themeId == "dynamic" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val scheme = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            return AppPalette(
                id = "dynamic",
                isLight = !isDark,
                bg = scheme.background,
                card = scheme.surfaceContainer,
                cardBorder = scheme.outlineVariant,
                inputBg = scheme.surfaceContainerHigh,
                navBg = scheme.surfaceContainerLow,
                accent = scheme.primary,
                textPrimary = scheme.onBackground,
                textMuted = scheme.onSurfaceVariant,
                okGreen = if (isDark) Color(0xFF4ADE80) else Color(0xFF1E8E3E),
            )
        }
        return STATIC_PALETTES.firstOrNull { it.id == themeId } ?: STATIC_PALETTES.first()
    }
}

object AppIconManager {
    val ICONS: List<AppIconOption> = listOf(
        AppIconOption("classic", ".LauncherClassic", "icon_classic", R.drawable.ic_preview_classic),
        AppIconOption("amoled", ".LauncherAmoled", "icon_amoled", R.drawable.ic_preview_amoled),
        AppIconOption("violet", ".LauncherViolet", "icon_violet", R.drawable.ic_preview_violet),
        AppIconOption("emerald", ".LauncherEmerald", "icon_emerald", R.drawable.ic_preview_emerald),
        AppIconOption("ocean", ".LauncherOcean", "icon_ocean", R.drawable.ic_preview_ocean),
        AppIconOption("sunset", ".LauncherSunset", "icon_sunset", R.drawable.ic_preview_sunset),
        AppIconOption("light", ".LauncherLight", "icon_light", R.drawable.ic_preview_light),
    )

    fun applyIcon(context: Context, iconId: String) {
        val target = ICONS.firstOrNull { it.id == iconId } ?: return
        val pm = context.packageManager
        val pkg = context.packageName
        // Enable target first so the launcher always sees at least one active entry
        pm.setComponentEnabledSetting(
            ComponentName(pkg, pkg + target.aliasClass),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        for (opt in ICONS) {
            if (opt.id == target.id) continue
            pm.setComponentEnabledSetting(
                ComponentName(pkg, pkg + opt.aliasClass),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
