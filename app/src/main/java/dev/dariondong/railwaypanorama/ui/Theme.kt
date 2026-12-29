package dev.dariondong.railwaypanorama.ui

import androidx.compose.ui.graphics.Color

enum class RpTheme { DARK, LIGHT }

class MapColors(
    val ocean: Int,
    val land: Int,
    val china: Int,
    val lake: Int,
    val river: Int,
    val province: Int,
    val nation: Int,
    val provinceLabel: Int,
    val city: Int,
    val cityHalo: Int,
    val rail: IntArray,
    val station: Int,
    val stationStroke: Int,
    val stationLabel: Int,
    val stationHalo: Int,
    val route: Int,
    val routeCasing: Int,
    val routePassed: Int,
    val traffic: IntArray,
    val trainStroke: Int,
    val labelColor: Int,
    val labelHalo: Int,
)

private fun rgb(hex: String): Int = android.graphics.Color.parseColor(hex)

private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
    (a shl 24) or (r shl 16) or (g shl 8) or b

val DARK_MAP_COLORS = MapColors(
    ocean = rgb("#0a0f1a"),
    land = rgb("#101826"),
    china = rgb("#142033"),
    lake = rgb("#10223a"),
    river = rgb("#15304f"),
    province = rgb("#2b3d58"),
    nation = rgb("#46618a"),
    provinceLabel = rgb("#2f4466"),
    city = rgb("#7288aa"),
    cityHalo = rgb("#0a0f1a"),
    rail = intArrayOf(
        rgb("#4fb6ff"), rgb("#2f8fdc"), rgb("#7d8ca5"), rgb("#56647c"),
        rgb("#56647c"), rgb("#5b6a82"), rgb("#4a5568"),
    ),
    station = rgb("#dfe8f5"),
    stationStroke = rgb("#0a0f1a"),
    stationLabel = rgb("#c9d6ea"),
    stationHalo = rgb("#0a0f1a"),
    route = rgb("#ffe066"),
    routeCasing = argb(64, 255, 224, 102),
    routePassed = rgb("#8a7a3a"),
    traffic = intArrayOf(
        rgb("#1d3557"), rgb("#2a6f97"), rgb("#43aa8b"),
        rgb("#f9c74f"), rgb("#f3722c"), rgb("#f94144"),
    ),
    trainStroke = argb(230, 8, 12, 20),
    labelColor = argb(255, 230, 237, 247),
    labelHalo = argb(230, 10, 15, 26),
)

val LIGHT_MAP_COLORS = MapColors(
    ocean = rgb("#dfe7ef"),
    land = rgb("#eef0ec"),
    china = rgb("#fbfaf5"),
    lake = rgb("#cddff0"),
    river = rgb("#b9d2ea"),
    province = rgb("#c6cbd4"),
    nation = rgb("#8f9bb0"),
    provinceLabel = rgb("#b3bccb"),
    city = rgb("#6f7a8c"),
    cityHalo = rgb("#fbfaf5"),
    rail = intArrayOf(
        rgb("#1d6fd6"), rgb("#3d8fe6"), rgb("#707a8a"), rgb("#9aa3b2"),
        rgb("#9aa3b2"), rgb("#9aa3b2"), rgb("#b4bac5"),
    ),
    station = rgb("#ffffff"),
    stationStroke = rgb("#39424f"),
    stationLabel = rgb("#2d3440"),
    stationHalo = rgb("#ffffff"),
    route = rgb("#e8590c"),
    routeCasing = argb(46, 232, 89, 12),
    routePassed = rgb("#f4b183"),
    traffic = intArrayOf(
        rgb("#c6dbef"), rgb("#6baed6"), rgb("#41ab5d"),
        rgb("#fdae61"), rgb("#f46d43"), rgb("#d73027"),
    ),
    trainStroke = argb(235, 255, 255, 255),
    labelColor = argb(255, 33, 37, 41),
    labelHalo = argb(230, 255, 255, 255),
)

val TRAIN_COLORS: Map<Char, Pair<Int, Int>> = mapOf(
    'G' to (argb(255, 255, 77, 79) to argb(255, 224, 36, 36)),
    'C' to (argb(255, 255, 133, 192) to argb(255, 214, 51, 132)),
    'D' to (argb(255, 255, 169, 64) to argb(255, 230, 119, 0)),
    'Z' to (argb(255, 179, 127, 235) to argb(255, 132, 94, 247)),
    'T' to (argb(255, 255, 214, 102) to argb(255, 191, 144, 0)),
    'K' to (argb(255, 115, 209, 61) to argb(255, 55, 150, 30)),
    'S' to (argb(255, 54, 207, 201) to argb(255, 12, 140, 140)),
    'Y' to (argb(255, 149, 222, 100) to argb(255, 80, 160, 40)),
    'L' to (argb(255, 211, 173, 247) to argb(255, 150, 100, 200)),
    'O' to (argb(255, 191, 191, 191) to argb(255, 110, 110, 110)),
)

fun trainColor(cls: Char, theme: RpTheme): Int =
    (TRAIN_COLORS[cls] ?: TRAIN_COLORS['O']!!).let { if (theme == RpTheme.LIGHT) it.second else it.first }

val TRAIN_CLASS_NAMES: Map<Char, String> = mapOf(
    'G' to "高速动车组",
    'C' to "城际动车组",
    'D' to "动车组",
    'Z' to "直达特快",
    'T' to "特快",
    'K' to "快速",
    'S' to "市郊列车",
    'Y' to "旅游列车",
    'L' to "临时客车",
    'O' to "普快/普客",
)

val TRAIN_CLASS_SHORT: Map<Char, String> = mapOf(
    'G' to "高铁",
    'C' to "城际",
    'D' to "动车",
    'Z' to "直达",
    'T' to "特快",
    'K' to "快速",
    'S' to "市郊",
    'Y' to "旅游",
    'L' to "临客",
    'O' to "普客",
)

val LABEL_PRIORITY: Map<Char, Int> = mapOf(
    'G' to 9, 'D' to 8, 'C' to 6, 'Z' to 7, 'T' to 6, 'K' to 5, 'O' to 3, 'S' to 3, 'Y' to 2, 'L' to 2,
)

class UiColors(
    val background: Color,
    val card: Color,
    val cardSolid: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val accent: Color,
    val accent2: Color,
    val danger: Color,
    val ok: Color,
    val input: Color,
    val hover: Color,
    val active: Color,
    val rowPassed: Color,
    val logoBg: Color,
    val railHsr: Color,
)

fun uiColors(theme: RpTheme): UiColors = if (theme == RpTheme.DARK) UiColors(
    background = Color(0xFF0A0F1A),
    card = Color(0xE00D1421),
    cardSolid = Color(0xFF0F1726),
    border = Color(0x2E7D9BC8),
    text = Color(0xFFE6EDF7),
    muted = Color(0xFF8A9AB3),
    faint = Color(0xFF5C6B84),
    accent = Color(0xFF4FB6FF),
    accent2 = Color(0xFFFFE066),
    danger = Color(0xFFFF6B6B),
    ok = Color(0xFF52C41A),
    input = Color(0x0FFFFFFF),
    hover = Color(0x12FFFFFF),
    active = Color(0x294FB6FF),
    rowPassed = Color(0xFF6C7A92),
    logoBg = Color(0xFF0F1A2C),
    railHsr = Color(0xFF4FB6FF),
) else UiColors(
    background = Color(0xFFDFE7EF),
    card = Color(0xEDFFFFFF),
    cardSolid = Color(0xFFFFFFFF),
    border = Color(0x1F142846),
    text = Color(0xFF1C2430),
    muted = Color(0xFF5F6B7D),
    faint = Color(0xFF98A2B3),
    accent = Color(0xFF1D6FD6),
    accent2 = Color(0xFFE8590C),
    danger = Color(0xFFD92D20),
    ok = Color(0xFF3F9142),
    input = Color(0x0D0F1E3C),
    hover = Color(0x0D0F1E3C),
    active = Color(0x1A1D6FD6),
    rowPassed = Color(0xFF98A2B3),
    logoBg = Color(0xFFEAF2FB),
    railHsr = Color(0xFF1D6FD6),
)
