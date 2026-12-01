package pl.planlekcji.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Kolory jednego przedmiotu: tło (tint), tekst na tle i akcent (pasek postępu, obramowanie). */
data class SubjectColor(
    val container: Color,
    val onContainer: Color,
    val accent: Color,
)

/**
 * Każdy przedmiot dostaje automatycznie swój kolor — ten sam w aplikacji, w widoku tygodnia
 * i na widgetach. Kolor zależy tylko od nazwy, więc „Matematyka” jest zawsze tego samego koloru.
 */
object SubjectPalette {

    /** Stopnie 50 / 200 / 600 / 800 kolejnych barw (jasny motyw: tło 50, tekst 800; ciemny: tło 800, tekst 50). */
    private val ramps: List<LongArray> = listOf(
        longArrayOf(0xFFE1F5EE, 0xFF5DCAA5, 0xFF0F6E56, 0xFF085041), // morski
        longArrayOf(0xFFFAECE7, 0xFFF0997B, 0xFF993C1D, 0xFF712B13), // koral
        longArrayOf(0xFFEEEDFE, 0xFFAFA9EC, 0xFF534AB7, 0xFF3C3489), // fiolet
        longArrayOf(0xFFE6F1FB, 0xFF85B7EB, 0xFF185FA5, 0xFF0C447C), // niebieski
        longArrayOf(0xFFFAEEDA, 0xFFEF9F27, 0xFF854F0B, 0xFF633806), // bursztyn
        longArrayOf(0xFFFBEAF0, 0xFFED93B1, 0xFF993556, 0xFF72243E), // róż
        longArrayOf(0xFFEAF3DE, 0xFF97C459, 0xFF3B6D11, 0xFF27500A), // zieleń
    )

    private val light = ramps.map { SubjectColor(Color(it[0]), Color(it[3]), Color(it[2])) }
    private val dark = ramps.map { SubjectColor(Color(it[3]), Color(it[0]), Color(it[1])) }

    /** AMOLED: tło prawie czarne, kolor przedmiotu tylko w tekście i akcentach (paski, obramowania). */
    private val amoled = ramps.map { SubjectColor(Color(0xFF0E0E11), Color(it[0]), Color(it[1])) }

    /** Odwołane lekcje — szare, bez koloru przedmiotu. */
    val canceledLight = SubjectColor(Color(0xFFF1EFE8), Color(0xFF5F5E5A), Color(0xFF888780))
    val canceledDark = SubjectColor(Color(0xFF2C2C2A), Color(0xFFB4B2A9), Color(0xFF888780))
    val canceledAmoled = SubjectColor(Color(0xFF0A0A0C), Color(0xFF8A8B94), Color(0xFF5C5E69))

    fun amoledColorFor(subject: String) = amoled[indexFor(subject)]

    val size: Int get() = ramps.size

    fun indexFor(subject: String): Int = Math.floorMod(normalize(subject).hashCode(), ramps.size)

    fun colorFor(subject: String, darkTheme: Boolean): SubjectColor =
        (if (darkTheme) dark else light)[indexFor(subject)]

    fun lightColorFor(subject: String) = light[indexFor(subject)]
    fun darkColorFor(subject: String) = dark[indexFor(subject)]

    /** „ Matematyka ” i „matematyka” to ten sam przedmiot. */
    internal fun normalize(subject: String): String = subject.trim().lowercase()
}

@Composable
fun subjectColor(subject: String, canceled: Boolean = false): SubjectColor {
    val dark = LocalDarkTheme.current
    return when {
        LocalAmoled.current -> if (canceled) SubjectPalette.canceledAmoled else SubjectPalette.amoledColorFor(subject)
        canceled && dark -> SubjectPalette.canceledDark
        canceled -> SubjectPalette.canceledLight
        else -> SubjectPalette.colorFor(subject, dark)
    }
}
