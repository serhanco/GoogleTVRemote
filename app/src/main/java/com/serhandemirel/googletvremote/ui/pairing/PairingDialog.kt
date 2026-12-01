package com.serhandemirel.googletvremote.ui.pairing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhonelinkLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.serhandemirel.googletvremote.ui.components.rememberRemoteHaptics
import com.serhandemirel.googletvremote.ui.model.PairingUiState

private val HEX_CHARS = setOf(
    '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
    'A', 'B', 'C', 'D', 'E', 'F'
)

@Composable
fun PairingDialog(
    pairingState: PairingUiState,
    hapticsEnabled: Boolean,
    onSubmitPin: (String) -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit
) {
    if (pairingState is PairingUiState.Idle) return

    val haptics = rememberRemoteHaptics(hapticsEnabled)
    var pin by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    val tvName = when (pairingState) {
        is PairingUiState.Connecting -> pairingState.tvName
        is PairingUiState.WaitingForPin -> pairingState.tvName
        is PairingUiState.Verifying -> pairingState.tvName
        is PairingUiState.Error -> pairingState.tvName
        PairingUiState.Idle -> ""
    }

    // Clear PIN when a fresh pairing session begins
    LaunchedEffect(pairingState) {
        if (pairingState is PairingUiState.Connecting) {
            pin = ""
        } else if (pairingState is PairingUiState.WaitingForPin) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        icon = {
            Icon(
                imageVector = if (pairingState is PairingUiState.Error) {
                    Icons.Rounded.ErrorOutline
                } else {
                    Icons.Rounded.PhonelinkLock
                },
                contentDescription = null,
                tint = if (pairingState is PairingUiState.Error) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        },
        title = {
            Text(
                text = "Pair with $tvName",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (pairingState) {
                    is PairingUiState.Connecting -> {
                        Spacer(modifier = Modifier.height(6.dp))
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Connecting to TV for pairing…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    is PairingUiState.Verifying -> {
                        Spacer(modifier = Modifier.height(6.dp))
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Verifying PIN with TV…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    is PairingUiState.WaitingForPin -> {
                        Text(
                            text = "Enter the 6-character code shown on your TV screen (0–9, A–F).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        HexPinBoxes(
                            pin = pin,
                            hasError = pairingState.errorMessage != null,
                            focusRequester = focusRequester,
                            onPinChange = { raw ->
                                val filtered = raw.uppercase()
                                    .filter { it in HEX_CHARS }
                                    .take(6)
                                if (filtered != pin) {
                                    pin = filtered
                                    haptics.tick()
                                }
                            },
                            onDone = {
                                if (pin.length == 6) {
                                    haptics.confirm()
                                    onSubmitPin(pin)
                                }
                            }
                        )

                        if (pairingState.errorMessage != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                            ) {
                                Text(
                                    text = pairingState.errorMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    is PairingUiState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                        ) {
                            Text(
                                text = pairingState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    PairingUiState.Idle -> Unit
                }
            }
        },
        confirmButton = {
            when (pairingState) {
                is PairingUiState.WaitingForPin -> {
                    Button(
                        onClick = {
                            haptics.confirm()
                            onSubmitPin(pin)
                        },
                        enabled = pin.length == 6
                    ) {
                        Text("Pair")
                    }
                }

                is PairingUiState.Error -> {
                    Button(
                        onClick = {
                            haptics.tap()
                            pin = ""
                            onRetry()
                        }
                    ) {
                        Text("Try Again")
                    }
                }

                else -> Unit
            }
        },
        dismissButton = {
            TextButton(onClick = {
                haptics.tap()
                onCancel()
            }) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun HexPinBoxes(
    pin: String,
    hasError: Boolean,
    focusRequester: FocusRequester,
    onPinChange: (String) -> Unit,
    onDone: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { runCatching { focusRequester.requestFocus() } },
        contentAlignment = Alignment.Center
    ) {
        // Hidden BasicTextField captures uppercase hex input cleanly
        BasicTextField(
            value = pin,
            onValueChange = onPinChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier
                .focusRequester(focusRequester)
                .size(1.dp)
                .alpha(0f)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(6) { index ->
                val char = pin.getOrNull(index)
                val isActive = index == pin.length || (pin.length == 6 && index == 5)
                val borderColor = when {
                    hasError -> MaterialTheme.colorScheme.error
                    isActive -> MaterialTheme.colorScheme.primary
                    char != null -> MaterialTheme.colorScheme.outline
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                Surface(
                    modifier = Modifier.size(width = 40.dp, height = 52.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = char?.toString() ?: "",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
