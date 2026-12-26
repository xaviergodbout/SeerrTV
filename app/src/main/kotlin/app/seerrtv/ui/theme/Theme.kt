package app.seerrtv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seerrtv.platform.BodyFont
import app.seerrtv.platform.DisplayFont

object Palette {
    val Ink = Color(0xFF090B10)
    val Surface = Color(0xFF151922)
    val Raised = Color(0xFF222834)
    val Line = Color(0x1FFFFFFF)
    val Ivory = Color(0xFFF5F1E8)
    val Soft = Color(0xFFB4B8C2)
    val Faint = Color(0xFF858B98)

    /** Seerr's indigo, kept for requests: the action, and titles that are on their way. */
    val Indigo = Color(0xFF9A94FF)
    val Green = Color(0xFF5BD59A)
    val Amber = Color(0xFFF6BD55)
    val Coral = Color(0xFFFF7A6B)
}

object Type {
    val Hero = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.4).sp, color = Palette.Ivory)
    val Title = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.2).sp, color = Palette.Ivory)
    val Heading = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp, color = Palette.Ivory)
    val Body = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp, color = Palette.Soft)
    val Label = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, color = Palette.Ivory)
    val Small = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, color = Palette.Soft)
}

/**
 * Colour stops that go from [from] to [to] without a visible start or end. A plain two-colour gradient changes slope
 * all at once where it begins, and on a dark screen the eye reads that as an edge.
 */
fun easedStops(start: Float, from: Color, end: Float, to: Color): Array<Pair<Float, Color>> = Array(17) { i ->
    val t = i / 16f
    start + (end - start) * t to lerp(from, to, t * t * t * (t * (t * 6 - 15) + 10))
}

object Shapes {
    val Card = RoundedCornerShape(8.dp)
    val Panel = RoundedCornerShape(12.dp)
    val Pill = RoundedCornerShape(50)
}

object Space {
    /** Distance kept from the edges of the screen, which some TVs cut off. */
    val Edge = 48.dp
    val Rail = 72.dp
}
