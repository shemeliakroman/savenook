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
    val accentSecondary: Color = accent,
    val isAnimated: Boolean = false,
    val animKind: String = "",
)

data class AppIconOption(
    val id: String,
    val aliasClass: String,
    val labelKey: String,
    val previewResId: Int,
)

object ThemeSystem {
    val CLASSIC_PALETTES: List<AppPalette> = listOf(
        AppPalette(
            id = "dark",
            isLight = false,
            bg = Color(0xFF141418),
            card = Color(0xFF1E1E24),
            cardBorder = Color(0xFF2B2B34),
            inputBg = Color(0xFF18181D),
            navBg = Color(0xFF19191F),
            accent = Color(0xFFE5383B),
            accentSecondary = Color(0xFFFF6B6B),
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
            accentSecondary = Color(0xFFFF5964),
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
            accentSecondary = Color(0xFFFF6B6B),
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
            accentSecondary = Color(0xFF6366F1),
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
            accentSecondary = Color(0xFF14B8A6),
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
            accentSecondary = Color(0xFFEC4899),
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
            accentSecondary = Color(0xFFEF4444),
            textPrimary = Color(0xFFFFF4EF),
            textMuted = Color(0xFFB09088),
            okGreen = Color(0xFF4ADE80),
        ),
        // New crafted static themes
        AppPalette(
            id = "nord",
            isLight = false,
            bg = Color(0xFF1F2430),
            card = Color(0xFF272E3D),
            cardBorder = Color(0xFF3B4559),
            inputBg = Color(0xFF232938),
            navBg = Color(0xFF242B3A),
            accent = Color(0xFF88C0D0),
            accentSecondary = Color(0xFF81A1C1),
            textPrimary = Color(0xFFECEFF4),
            textMuted = Color(0xFF9AA5B8),
            okGreen = Color(0xFFA3BE8C),
        ),
        AppPalette(
            id = "sakura",
            isLight = false,
            bg = Color(0xFF1A1118),
            card = Color(0xFF251822),
            cardBorder = Color(0xFF3E2839),
            inputBg = Color(0xFF20141E),
            navBg = Color(0xFF21151F),
            accent = Color(0xFFF472B6),
            accentSecondary = Color(0xFFFB7185),
            textPrimary = Color(0xFFFFF0F6),
            textMuted = Color(0xFFB896AA),
            okGreen = Color(0xFF4ADE80),
        ),
        AppPalette(
            id = "mocha",
            isLight = false,
            bg = Color(0xFF17120E),
            card = Color(0xFF221A14),
            cardBorder = Color(0xFF3A2C22),
            inputBg = Color(0xFF1C1611),
            navBg = Color(0xFF1E1712),
            accent = Color(0xFFD9A05B),
            accentSecondary = Color(0xFFB87333),
            textPrimary = Color(0xFFF7EFE6),
            textMuted = Color(0xFFAB9888),
            okGreen = Color(0xFF6EE7B7),
        ),
        AppPalette(
            id = "cyberpunk",
            isLight = false,
            bg = Color(0xFF0B0818),
            card = Color(0xFF140E29),
            cardBorder = Color(0xFF312061),
            inputBg = Color(0xFF100B22),
            navBg = Color(0xFF110B24),
            accent = Color(0xFFFF2A85),
            accentSecondary = Color(0xFF00F0FF),
            textPrimary = Color(0xFFF5F3FF),
            textMuted = Color(0xFF9C91C4),
            okGreen = Color(0xFF00F5A0),
        ),
        AppPalette(
            id = "forest",
            isLight = false,
            bg = Color(0xFF0E1510),
            card = Color(0xFF152018),
            cardBorder = Color(0xFF263B2C),
            inputBg = Color(0xFF121C15),
            navBg = Color(0xFF131D16),
            accent = Color(0xFF84CC16),
            accentSecondary = Color(0xFFEAB308),
            textPrimary = Color(0xFFEDF7EF),
            textMuted = Color(0xFF8DA693),
            okGreen = Color(0xFF4ADE80),
        ),
    )

    val ANIMATED_PALETTES: List<AppPalette> = listOf(
        AppPalette(
            id = "starfall",
            isLight = false,
            bg = Color(0xFF070B18),
            card = Color(0xD610172B),
            cardBorder = Color(0xFF253459),
            inputBg = Color(0xCC0D1324),
            navBg = Color(0xE80A0F1F),
            accent = Color(0xFF60A5FA),
            accentSecondary = Color(0xFFA78BFA),
            textPrimary = Color(0xFFF0F5FF),
            textMuted = Color(0xFF8C9EC4),
            okGreen = Color(0xFF4ADE80),
            isAnimated = true,
            animKind = "starfall",
        ),
        AppPalette(
            id = "aurora",
            isLight = false,
            bg = Color(0xFF061117),
            card = Color(0xD60D1F29),
            cardBorder = Color(0xFF1D3D4D),
            inputBg = Color(0xCC0A1820),
            navBg = Color(0xE808161E),
            accent = Color(0xFF2DD4BF),
            accentSecondary = Color(0xFF8B5CF6),
            textPrimary = Color(0xFFECFEFF),
            textMuted = Color(0xFF87AEB8),
            okGreen = Color(0xFF34D399),
            isAnimated = true,
            animKind = "aurora",
        ),
        AppPalette(
            id = "synthwave",
            isLight = false,
            bg = Color(0xFF11071F),
            card = Color(0xD61C0E33),
            cardBorder = Color(0xFF3C2166),
            inputBg = Color(0xCC160B29),
            navBg = Color(0xE8140926),
            accent = Color(0xFFE879F9),
            accentSecondary = Color(0xFF38BDF8),
            textPrimary = Color(0xFFFAF5FF),
            textMuted = Color(0xFFA992CC),
            okGreen = Color(0xFF4ADE80),
            isAnimated = true,
            animKind = "synthwave",
        ),
        AppPalette(
            id = "embers",
            isLight = false,
            bg = Color(0xFF140B09),
            card = Color(0xD621120E),
            cardBorder = Color(0xFF40221A),
            inputBg = Color(0xCC1B0F0C),
            navBg = Color(0xE8180D0A),
            accent = Color(0xFFFB923C),
            accentSecondary = Color(0xFFEF4444),
            textPrimary = Color(0xFFFFF6F0),
            textMuted = Color(0xFFB59184),
            okGreen = Color(0xFF4ADE80),
            isAnimated = true,
            animKind = "embers",
        ),
        AppPalette(
            id = "deep_ocean",
            isLight = false,
            bg = Color(0xFF05101C),
            card = Color(0xD60B1D30),
            cardBorder = Color(0xFF183754),
            inputBg = Color(0xCC091828),
            navBg = Color(0xE8071422),
            accent = Color(0xFF0EA5E9),
            accentSecondary = Color(0xFF22D3EE),
            textPrimary = Color(0xFFEBF7FF),
            textMuted = Color(0xFF7FA4C2),
            okGreen = Color(0xFF4ADE80),
            isAnimated = true,
            animKind = "deep_ocean",
        ),
    )

    val STATIC_PALETTES: List<AppPalette> = CLASSIC_PALETTES + ANIMATED_PALETTES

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
                accentSecondary = scheme.tertiary,
                textPrimary = scheme.onBackground,
                textMuted = scheme.onSurfaceVariant,
                okGreen = if (isDark) Color(0xFF4ADE80) else Color(0xFF1E8E3E),
            )
        }
        return STATIC_PALETTES.firstOrNull { it.id == themeId } ?: CLASSIC_PALETTES.first()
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
