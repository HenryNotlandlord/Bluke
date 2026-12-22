package dev.arnv.bluke.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

const val BUILTIN_KEYBOARD_THEME_PREFIX = "builtin:"
const val CUSTOM_KEYBOARD_THEME_PREFIX = "custom:"

enum class BuiltinKeyboardTheme(
    val displayName: String,
    internal val legacySource: KeyboardLayoutType?,
) {
    OLIVIA("Olivia", KeyboardLayoutType.OLIVIA_75),
    DRACULA("Dracula", KeyboardLayoutType.DRACULA_75),
    CAFE("Cafe", KeyboardLayoutType.CAFE_65),
    HHKB("HHKB", KeyboardLayoutType.HHKB_60),
    MODEL_M("Model M", KeyboardLayoutType.MODEL_M_VINTAGE),
    MIZU("Mizu", KeyboardLayoutType.MIZU_65),
    LASER("Laser", KeyboardLayoutType.LASER_75),
    OBLIVION("Oblivion", KeyboardLayoutType.OBLIVION_75),
    NINE_ZERO_ZERO_NINE("9009", KeyboardLayoutType.NINE_ZERO_ZERO_NINE_TKL),
    EIGHT_ZERO_ZERO_EIGHT("8008", KeyboardLayoutType.EIGHT_ZERO_ZERO_EIGHT_65),
    PIXEL_BLOCKS("像素方块", null),
    OWL_LETTER("猫头鹰的来信", null);

    val id: String get() = "$BUILTIN_KEYBOARD_THEME_PREFIX$name"

    companion object {
        fun fromLegacy(type: KeyboardLayoutType): BuiltinKeyboardTheme =
            entries.first { it.legacySource == type }
    }
}

data class KeyboardKeyStyle(
    val backgroundArgb: Int,
    val legendArgb: Int,
    val legendScale: Float = 1f,
)

data class KeyboardThemeDefinition(
    val id: String,
    val name: String,
    val plateArgb: Int,
    val alphaStyle: KeyboardKeyStyle,
    val modifierStyle: KeyboardKeyStyle,
    val accentStyle: KeyboardKeyStyle,
    val keyOverrides: Map<String, KeyboardKeyStyle> = emptyMap(),
    val editable: Boolean = false,
    val caseArgb: Int = 0xFF1E1E20.toInt(),
    val caseMetallic: Boolean = false,
    val pixelBlocks: Boolean = false,
    val owlLetter: Boolean = false,
) {
    fun styleFor(key: KeyLayoutInfo): KeyboardKeyStyle = keyOverrides[key.styleId] ?: when (key.category) {
        KeyColorCategory.ALPHA -> alphaStyle
        KeyColorCategory.MOD -> modifierStyle
        KeyColorCategory.ACCENT -> accentStyle
    }
}

object KeyboardThemeCatalog {
    val builtIns: List<KeyboardThemeDefinition> = BuiltinKeyboardTheme.entries.map { preset ->
        if (preset == BuiltinKeyboardTheme.PIXEL_BLOCKS) {
            KeyboardThemeDefinition(
                id = preset.id,
                name = preset.displayName,
                plateArgb = PixelBlocksSkin.PLATE.toArgb(),
                alphaStyle = KeyboardKeyStyle(
                    PixelBlocksSkin.ALPHA_BG.toArgb(),
                    PixelBlocksSkin.ALPHA_LEGEND.toArgb(),
                ),
                modifierStyle = KeyboardKeyStyle(
                    PixelBlocksSkin.MOD_BG.toArgb(),
                    PixelBlocksSkin.MOD_LEGEND.toArgb(),
                ),
                accentStyle = KeyboardKeyStyle(
                    PixelBlocksSkin.ACCENT_BG.toArgb(),
                    PixelBlocksSkin.ACCENT_LEGEND.toArgb(),
                ),
                caseArgb = PixelBlocksSkin.CASE.toArgb(),
                pixelBlocks = true,
            )
        } else if (preset == BuiltinKeyboardTheme.OWL_LETTER) {
            KeyboardThemeDefinition(
                id = preset.id,
                name = preset.displayName,
                plateArgb = OwlLetterSkin.PLATE.toArgb(),
                alphaStyle = KeyboardKeyStyle(
                    OwlLetterSkin.ALPHA_BG.toArgb(),
                    OwlLetterSkin.ALPHA_LEGEND.toArgb(),
                ),
                modifierStyle = KeyboardKeyStyle(
                    OwlLetterSkin.MOD_BG.toArgb(),
                    OwlLetterSkin.MOD_LEGEND.toArgb(),
                ),
                accentStyle = KeyboardKeyStyle(
                    OwlLetterSkin.ACCENT_BG.toArgb(),
                    OwlLetterSkin.ACCENT_LEGEND.toArgb(),
                ),
                caseArgb = OwlLetterSkin.CASE.toArgb(),
                owlLetter = true,
            )
        } else {
            val palette = Colorways.PALETTES.getValue(preset.legacySource!!)
            KeyboardThemeDefinition(
                id = preset.id,
                name = preset.displayName,
                plateArgb = palette.bgCode.toArgb(),
                alphaStyle = KeyboardKeyStyle(palette.alphaBg.toArgb(), palette.alphaLegend.toArgb()),
                modifierStyle = KeyboardKeyStyle(palette.modBg.toArgb(), palette.modLegend.toArgb()),
                accentStyle = KeyboardKeyStyle(palette.accentBg.toArgb(), palette.accentLegend.toArgb()),
            )
        }
    }

    val defaultTheme: KeyboardThemeDefinition = builtIns.first { it.id == BuiltinKeyboardTheme.OBLIVION.id }

    fun builtIn(id: String?): KeyboardThemeDefinition? = builtIns.firstOrNull { it.id == id }

    fun previewColors(theme: KeyboardThemeDefinition): List<Color> =
        if (theme.pixelBlocks) {
            listOf(
                Color(0xFFE9E9E4),
                Color(0xFF5FAF46),
                Color(0xFFF08A6A),
                Color(0xFF3A74D8),
            )
        } else if (theme.owlLetter) {
            listOf(
                OwlPalette.PARCHMENT,
                OwlPalette.BRICK,
                OwlPalette.FOG,
                OwlPalette.GOLD,
            )
        } else {
            listOf(
                Color(theme.caseArgb),
                Color(theme.plateArgb),
                Color(theme.alphaStyle.backgroundArgb),
                Color(theme.accentStyle.backgroundArgb),
            )
        }
}
