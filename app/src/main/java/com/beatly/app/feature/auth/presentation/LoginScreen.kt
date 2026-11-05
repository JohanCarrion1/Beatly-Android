package com.beatly.app.feature.auth.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.beatly.app.R
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Error
import com.beatly.app.core.designsystem.OnBackground
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.component.BeatlyButton
import com.beatly.app.core.designsystem.component.BeatlyTextField

@Composable
fun LoginScreen(
    state: LoginUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onLogin: () -> Unit,
    onGoogleLogin: (GoogleAccount) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showGoogleDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .systemBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Dimens.SpaceLg),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_splash_logo),
                contentDescription = null,
                modifier = Modifier.size(Dimens.ArtworkMd),
            )
            Spacer(Modifier.height(Dimens.SpaceLg))
            Text(
                text = "Inicia sesión",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(Dimens.SpaceSm))
            Text(
                text = "Accede a Beatly con tu cuenta",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Dimens.SpaceXl))

            BeatlyTextField(
                value = state.email,
                onValueChange = onEmailChange,
                label = "Correo electrónico",
                leadingIcon = Icons.Outlined.Mail,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Dimens.SpaceMd))
            BeatlyTextField(
                value = state.password,
                onValueChange = onPasswordChange,
                label = "Contraseña",
                leadingIcon = Icons.Outlined.Lock,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.error != null) {
                Spacer(Modifier.height(Dimens.SpaceMd))
                Text(
                    text = state.error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Error,
                )
            }

            Spacer(Modifier.height(Dimens.SpaceXl))
            BeatlyButton(
                text = "Entrar",
                onClick = onLogin,
                enabled = state.canSubmit,
                loading = state.isLoading,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(Dimens.SpaceLg))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = OnSurfaceVariant)
                Text(
                    text = "o",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Dimens.SpaceMd),
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = OnSurfaceVariant)
            }
            Spacer(Modifier.height(Dimens.SpaceLg))

            GoogleSignInButton(onClick = { showGoogleDialog = true })
        }

        if (showGoogleDialog) {
            GoogleSignInDialog(
                accounts = SAMPLE_GOOGLE_ACCOUNTS,
                onAccountSelected = { account ->
                    showGoogleDialog = false
                    onGoogleLogin(account)
                },
                onDismiss = { showGoogleDialog = false },
            )
        }
    }
}

@Composable
private fun GoogleSignInButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Dimens.RadiusPill)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, OnSurfaceVariant, shape)
            .clickable(onClick = onClick)
            .padding(vertical = Dimens.SpaceMd),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_google),
            contentDescription = null,
            modifier = Modifier.size(Dimens.IconMd),
        )
        Spacer(Modifier.width(Dimens.SpaceSm))
        Text(
            text = "Continuar con Google",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = OnBackground,
        )
    }
}
