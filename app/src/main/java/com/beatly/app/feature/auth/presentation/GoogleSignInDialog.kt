package com.beatly.app.feature.auth.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.Row
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnBackground
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.Surface
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.core.designsystem.component.UserAvatar

/** The handful of accounts the simulated Google chooser offers. */
val SAMPLE_GOOGLE_ACCOUNTS = listOf(
    GoogleAccount(
        displayName = "Jorge Carrión",
        email = "jorge.carrion@gmail.com",
        photoUrl = "https://picsum.photos/seed/beatly/200",
    ),
    GoogleAccount("Beatly Demo", "demo.beatly@gmail.com", null),
)

private val OTHER_ACCOUNT = GoogleAccount("Cuenta de Google", "cuenta@gmail.com", null)

/** A Google-style account picker. Purely local: selecting an account just starts the session. */
@Composable
fun GoogleSignInDialog(
    accounts: List<GoogleAccount>,
    onAccountSelected: (GoogleAccount) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(Dimens.RadiusLg),
            color = Surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(vertical = Dimens.SpaceMd)) {
                Text(
                    text = "Elige una cuenta",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = OnBackground,
                    modifier = Modifier.padding(horizontal = Dimens.SpaceLg),
                )
                Spacer(Modifier.height(Dimens.SpaceXs))
                Text(
                    text = "para continuar en Beatly",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Dimens.SpaceLg),
                )
                Spacer(Modifier.height(Dimens.SpaceSm))

                accounts.forEach { account ->
                    AccountRow(account = account, onClick = { onAccountSelected(account) })
                }

                HorizontalDivider(color = SurfaceVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAccountSelected(OTHER_ACCOUNT) }
                        .padding(horizontal = Dimens.SpaceLg, vertical = Dimens.SpaceMd),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PersonAdd,
                        contentDescription = null,
                        tint = OnBackground,
                        modifier = Modifier.size(Dimens.IconMd),
                    )
                    Spacer(Modifier.width(Dimens.SpaceMd))
                    Text(
                        text = "Usar otra cuenta",
                        style = MaterialTheme.typography.bodyLarge,
                        color = OnBackground,
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(text = "Cancelar", color = Primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountRow(
    account: GoogleAccount,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Dimens.SpaceLg, vertical = Dimens.SpaceSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UserAvatar(
            name = account.displayName,
            photoUrl = account.photoUrl,
            size = 40.dp,
        )
        Spacer(Modifier.width(Dimens.SpaceMd))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = account.displayName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = OnBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = account.email,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
