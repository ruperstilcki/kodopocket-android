package app.kodopocket.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kodopocket.R
import app.kodopocket.domain.CardKind

/** The four ways to add something (SPEC §7). */
enum class AddMethod { SCAN, IMAGE, MANUAL, DOCUMENT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(onDismiss: () -> Unit, onPick: (AddMethod) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(R.string.add),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
            AddOption(Icons.Outlined.PhotoCamera, R.string.add_scan, R.string.add_scan_hint) { onPick(AddMethod.SCAN) }
            AddOption(Icons.Outlined.Image, R.string.add_image, R.string.add_image_hint) { onPick(AddMethod.IMAGE) }
            AddOption(Icons.Outlined.Edit, R.string.add_manual, R.string.add_manual_hint) { onPick(AddMethod.MANUAL) }
            HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            AddOption(Icons.Outlined.Badge, R.string.add_document, R.string.add_document_hint) { onPick(AddMethod.DOCUMENT) }
            Text(
                stringResource(R.string.add_share_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
    }
}

/** Which document to add (SPEC §7.4); the scanner opens next. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KindSheet(onDismiss: () -> Unit, onPick: (CardKind) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                stringResource(R.string.add_document),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
            AddOption(Icons.Outlined.Badge, R.string.kind_id_card, R.string.kind_id_card_hint) { onPick(CardKind.ID_CARD) }
            AddOption(Icons.Outlined.Book, R.string.kind_passport, R.string.kind_passport_hint) { onPick(CardKind.PASSPORT) }
            AddOption(Icons.Outlined.DirectionsCar, R.string.kind_driving_license, R.string.kind_driving_license_hint) {
                onPick(CardKind.DRIVING_LICENSE)
            }
            AddOption(Icons.Outlined.CreditCard, R.string.kind_bank_card, R.string.kind_bank_card_hint) { onPick(CardKind.BANK_CARD) }
            AddOption(Icons.Outlined.HealthAndSafety, R.string.kind_health_card, R.string.kind_health_card_hint) {
                onPick(CardKind.HEALTH_CARD)
            }
            AddOption(Icons.Outlined.Style, R.string.kind_other, R.string.kind_other_hint) { onPick(CardKind.OTHER) }
        }
    }
}

@Composable
private fun AddOption(icon: ImageVector, title: Int, hint: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
