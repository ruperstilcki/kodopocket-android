package app.kodopocket.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kodopocket.R
import app.kodopocket.domain.CardNetwork

/**
 * A bank card drawn in its color (SPEC §5.1): network, chip, [number] as given (masked or not),
 * name and expiry. No logos: only the network's name in type.
 */
@Composable
fun BankCardFace(
    color: Int,
    title: String,
    network: CardNetwork?,
    number: String,
    name: String,
    expiry: String,
    modifier: Modifier = Modifier,
) {
    val colors = cardColors(color)
    val shape = RoundedCornerShape(16.dp)
    val soft = colors.content.copy(alpha = 0.75f)
    Column(
        modifier
            .fillMaxWidth()
            .aspectRatio(CARD_RATIO)
            .clip(shape)
            .background(colors.background)
            .then(if (colors.outline != null) Modifier.border(1.dp, colors.outline, shape) else Modifier)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                title,
                color = colors.content,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            network?.let {
                Text(it.label.uppercase(), color = colors.content, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
            }
        }
        Chip()
        Text(
            number.ifEmpty { "•••• •••• •••• ••••" },
            color = colors.content,
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.bank_face_name), color = soft, fontSize = 9.sp, letterSpacing = 0.5.sp)
                Text(
                    name.ifEmpty { "—" },
                    color = colors.content,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.bank_face_valid), color = soft, fontSize = 9.sp, letterSpacing = 0.5.sp)
                Text(expiry.ifEmpty { "—" }, color = colors.content, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
private fun Chip() {
    Box(
        Modifier
            .size(width = 42.dp, height = 31.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFD4B26A)),
        contentAlignment = Alignment.Center,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) {
                Box(
                    Modifier
                        .width(30.dp)
                        .height(1.dp)
                        .background(Color(0xFF9C7F3C)),
                )
            }
        }
    }
}
