package ph.baon.tracker

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF142F2C)
val Muted = Color(0xFF526862)
val Pine = Color(0xFF004F43)
val Leaf = Color(0xFF006B54)
val Lime = Color(0xFFD5F98D)
val Mint = Color(0xFFE1F2E9)
val Paper = Color(0xFFF5F7F3)
val Peach = Color(0xFFFFEADC)
val Rust = Color(0xFF983B19)
val Palette = lightColorScheme(
    primary = Leaf, onPrimary = Color.White, primaryContainer = Mint,
    onPrimaryContainer = Pine, secondaryContainer = Lime, onSecondaryContainer = Pine,
    background = Paper, surface = Color.White, onBackground = Ink, onSurface = Ink,
    onSurfaceVariant = Muted, outline = Muted, outlineVariant = Color(0xFFDBE4DD)
)
val Gap = Arrangement.spacedBy(12.dp)
val Corners = RoundedCornerShape(22.dp)
val Wide = Modifier.fillMaxWidth()

@Composable
fun Panel(color: Color = Color.White, content: @Composable ColumnScope.() -> Unit) {
    Surface(Wide, shape = Corners, color = color) {
        Column(Modifier.padding(18.dp), verticalArrangement = Gap, content = content)
    }
}

@Composable
fun Line(content: @Composable RowScope.() -> Unit) {
    Row(Wide, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Gap, content = content)
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 23.sp)
}

@Composable
fun Hint(text: String, color: Color = Muted) = Text(text, fontSize = 14.sp, lineHeight = 20.sp, color = color)

@Composable
fun Action(label: String, icon: ImageVector, modifier: Modifier = Modifier, tinted: Boolean = false,
           action: () -> Unit) {
    Button(action, modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (tinted) Mint else Leaf, contentColor = if (tinted) Pine else Color.White
        )) {
        Icon(icon, null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Symbol(icon: ImageVector, incoming: Boolean = true) {
    Box(Modifier.size(43.dp).background(if (incoming) Mint else Peach, CircleShape), Alignment.Center) {
        Icon(icon, null, tint = if (incoming) Leaf else Rust, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun HistoryItem(item: Entry, open: (Page) -> Unit) {
    val income = item.change > 0
    val icon = when {
        item.allowance != null -> Icons.Rounded.SouthWest
        item.expense == null -> Icons.Rounded.Savings
        else -> categoryIcon(item.title)
    }
    Row(Wide.clip(RoundedCornerShape(14.dp))
        .clickable(enabled = item.allowance != null || item.expense != null) {
            item.allowance?.let { open(Page.Income(it)) }
            item.expense?.let { open(Page.Detail(it)) }
        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Gap) {
        Symbol(icon, income)
        Column(Modifier.weight(1f)) {
            Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(item.detail, item.day.pretty()).filter(String::isNotBlank).joinToString(" · "),
                color = Muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text((if (income) "+" else "") + item.change.php(),
            color = if (income) Leaf else Ink, fontWeight = FontWeight.SemiBold)
    }
}

fun categoryIcon(name: String) = when (name.lowercase()) {
    "fare", "transport" -> Icons.Rounded.DirectionsBus
    "lunch", "food" -> Icons.Rounded.Restaurant
    "printing" -> Icons.Rounded.Print
    "school" -> Icons.Rounded.School
    else -> Icons.AutoMirrored.Rounded.ReceiptLong
}

@Composable
fun WalletArt() {
    Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val s = size.width
            drawCircle(Color(0xFF186858), s * .47f)
            drawRoundRect(Color(0xFF91DBA5), Offset(s*.14f, s*.3f), Size(s*.66f, s*.45f),
                androidx.compose.ui.geometry.CornerRadius(s*.09f))
            drawCircle(Lime, s*.2f, Offset(s*.58f, s*.3f))
            drawRoundRect(Color(0xFF35A17C), Offset(s*.14f, s*.45f), Size(s*.66f, s*.34f),
                androidx.compose.ui.geometry.CornerRadius(s*.07f))
            drawRoundRect(Lime, Offset(s*.58f, s*.54f), Size(s*.26f, s*.15f),
                androidx.compose.ui.geometry.CornerRadius(s*.06f))
            drawCircle(Pine, s*.025f, Offset(s*.66f, s*.615f))
        }
        Text("₱", Modifier.offset(x = 6.dp, y = (-16).dp), color = Pine, fontWeight = FontWeight.Black)
    }
}
