package app.livetv.home

import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** High-contrast colours for older eyes: every text colour is at least 4.5:1 on [page] and [card]. What is chosen is [chosen], or white on [picked]. */
class Palette(
    val page: Color, val card: Color, val bar: Color, val text: Color, val soft: Color, val chosen: Color, val picked: Color, val green: Color, val red: Color,
) {
    val accent = Color(0xFFDB1F2C) // behind white text; red is for what is live, for the microphone and for news of an update
    val button = Color(0xFF24364F) // behind white text
    /** Around a button in the colour of the page or of a card: in the light colours the two are nearly the same. */
    val edge = if (page.luminance() > 0.5f) Color(0xFF7C8AA0) else Color.Transparent
}

@Composable
fun Modifier.edge(corner: Dp) = border(1.5.dp, Ink.edge, RoundedCornerShape(corner))

private val Light = Palette(
    page = Color(0xFFF1F3F8), card = Color.White, bar = Color.White, text = Color(0xFF0F1B2D), soft = Color(0xFF44546A),
    chosen = Color(0xFF0B57AE), picked = Color(0xFF0B57AE), green = Color(0xFF1B6E2D), red = Color(0xFFA3281E),
)
private val Dark = Palette(
    page = Color(0xFF0B0E17), card = Color(0xFF1B202D), bar = Color(0xFF121622), text = Color.White, soft = Color(0xFFBCC4D2),
    chosen = Color(0xFF8AB4F8), picked = Color(0xFF2F72D6), green = Color(0xFF74DB8F), red = Color(0xFFFF8A80),
)
private val LocalInk = staticCompositionLocalOf { Light }
val Ink: Palette @Composable get() = LocalInk.current

private val LETTERS = listOf(1f, 1.15f, 1.3f)

/** Light or dark, whichever the phone is set to; it changes along with the phone. Letters have one of seven sizes: 15, 17, 19, 21, 23, 27 and 30 sp. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveTvTheme(content: @Composable () -> Unit) {
    val ink = if (isSystemInDarkTheme()) Dark else Light
    val colors = if (ink === Dark) darkColorScheme() else lightColorScheme()
    val density = LocalDensity.current
    val letters = Density(density.density, density.fontScale * LETTERS[Options.textSize])
    val side = if (Languages.CODES[Options.language] == "ur") LayoutDirection.Rtl else LayoutDirection.Ltr
    // Where the remote is gets a little lighter in the dark. Otherwise Android makes it dimmer than the things around it.
    val touch = if (TV) RippleConfiguration(Color.White, RippleAlpha(0.1f, if (ink === Dark) 0.1f else 0f, 0.1f, 0.1f)) else RippleConfiguration()
    CompositionLocalProvider(LocalInk provides ink, LocalDensity provides letters, LocalLayoutDirection provides side, LocalRippleConfiguration provides touch) {
        MaterialTheme(colors.copy(primary = ink.chosen, background = ink.page, surface = ink.card, onBackground = ink.text, onSurface = ink.text), content = content)
    }
}

class Look(private val english: String, private val hindi: String, val icon: String, val color: Color, private val maithili: String = hindi, val picture: Int? = null) {
    val label get() = say(english, hindi, maithili)
}

/** Phones older than Android 10 have no picture of the oil lamp. */
private val LAMP = if (android.graphics.Paint().hasGlyph("🪔")) "🪔" else "🙏"

private val LOOKS = mapOf(
    "News" to Look("News", "समाचार", "📰", Color(0xFF2F5BEA)),
    "Religious" to Look("Religious", "भक्ति", LAMP, Color(0xFFE8590C)),
    "Entertainment" to Look("TV Shows", "टीवी शो", "🎭", Color(0xFFD6336C)),
    "Movies" to Look("Movies", "फ़िल्में", "🎬", Color(0xFF8E2DE2), "फिल्म"),
    "Series" to Look("Serials", "सीरियल", "📺", Color(0xFF00897B)),
    "Music" to Look("Music", "संगीत", "🎤", Color(0xFFE91E63)),
    "Sports" to Look("Sports", "खेल", "🏏", Color(0xFF1E9E4A)),
    "Kids" to Look("Kids", "बच्चे", "🧸", Color(0xFFF08C00), "बच्चा"),
    "General" to Look("General", "सामान्य", "📺", Color(0xFF3D7EA6)),
    "Comedy" to Look("Comedy", "कॉमेडी", "😂", Color(0xFFE0A100)),
    "Documentary" to Look("Knowledge", "ज्ञान", "🌍", Color(0xFF1C7ED6)),
    "Education" to Look("Education", "शिक्षा", "🎓", Color(0xFF4C51BF)),
    "Culture" to Look("Culture", "संस्कृति", "💃", Color(0xFFA61E4D)),
    "Animation" to Look("Cartoons", "कार्टून", "🐭", Color(0xFF0C8599)),
    "Legislative" to Look("Parliament", "संसद", "🏛️", Color(0xFF5C6B7A)),
    "Lifestyle" to Look("Lifestyle", "जीवनशैली", "🌿", Color(0xFF5C940D)),
    "Classic" to Look("Classic", "पुराने", "📻", Color(0xFFA0522D), "पुरान"),
    "Business" to Look("Business", "कारोबार", "📈", Color(0xFF0B7285)),
    "Shop" to Look("Shopping", "शॉपिंग", "🛍️", Color(0xFFC2255C)),
    "Outdoor" to Look("Outdoor", "प्रकृति", "🏕️", Color(0xFF2B8A3E)),
    "Travel" to Look("Travel", "यात्रा", "✈️", Color(0xFF1971C2)),
    "Cooking" to Look("Cooking", "रसोई", "🍛", Color(0xFFD9480F), "भनसा"),
    "Family" to Look("Family", "परिवार", "👪", Color(0xFF7048E8)),
    "Public" to Look("Public", "जनहित", "📢", Color(0xFF546E7A)),
    "Auto" to Look("Auto", "गाड़ियाँ", "🚗", Color(0xFFC92A2A), "गाड़ी"),
    "Science" to Look("Science", "विज्ञान", "🔬", Color(0xFF1864AB)),
    "Weather" to Look("Weather", "मौसम", "⛅", Color(0xFF228BE6)),
    "Relax" to Look("Relax", "सुकून", "🧘", Color(0xFF2B8A78), "आराम"),
    OWN to Look("My list", "मेरी लिस्ट", "📋", Color(0xFF9C36B5), "हमर लिस्ट"),
    WORLD to Look("World", "दुनिया", "🌐", Color(0xFF5F3DC4)),
    GUJARATI to Look("Gujarati", "गुजराती", "🦁", Color(0xFFE67700)),
    MAITHILI to Look("Maithili", "मैथिली", "🐟", Color(0xFF087F5B), picture = R.drawable.ic_mithila),
)

/** With the categories that the app does not know yet at the end, so that a new one does not push the others away. */
fun newOnesLast(categories: List<String>) = categories.sortedBy { it !in LOOKS }

/** A category added upstream later still gets a tile, under its own name. */
fun lookOf(category: String) = LOOKS[category] ?: Look(category, category, "📺", Color(0xFF37474F))
