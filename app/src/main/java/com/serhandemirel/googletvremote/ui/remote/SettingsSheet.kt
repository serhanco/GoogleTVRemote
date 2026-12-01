package com.serhandemirel.googletvremote.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serhandemirel.googletvremote.ui.components.RemoteHaptics
import com.serhandemirel.googletvremote.ui.model.RemoteSettingsState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: RemoteSettingsState,
    haptics: RemoteHaptics,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleHardwareVolume: (Boolean) -> Unit,
    onTogglePreferTouchpad: (Boolean) -> Unit,
    onToggleIrFallback: (Boolean) -> Unit,
    onTriggerIrPower: () -> Unit,
    onOpenDevicePicker: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Remote Settings",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            SettingsToggleRow(
                icon = Icons.Rounded.Vibration,
                title = "Haptic Feedback",
                subtitle = "Crisp tactile vibrations on taps and swipes",
                checked = settings.hapticsEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) haptics.tap()
                    onToggleHaptics(enabled)
                }
            )

            SettingsToggleRow(
                icon = Icons.Rounded.VolumeUp,
                title = "Hardware Volume Keys",
                subtitle = "Use phone volume buttons to control TV while app is open",
                checked = settings.hardwareVolumeEnabled,
                onCheckedChange = { enabled ->
                    haptics.tap()
                    onToggleHardwareVolume(enabled)
                }
            )

            SettingsToggleRow(
                icon = Icons.Rounded.Gamepad,
                title = "Default to Touchpad",
                subtitle = if (settings.preferTouchpad) {
                    "Starts in Touchpad gesture mode"
                } else {
                    "Starts in D-Pad button mode"
                },
                checked = settings.preferTouchpad,
                onCheckedChange = { prefer ->
                    haptics.tap()
                    onTogglePreferTouchpad(prefer)
                }
            )

            if (settings.hasIrBlaster) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                SettingsToggleRow(
                    icon = Icons.Rounded.SettingsRemote,
                    title = "IR Blaster Power Fallback",
                    subtitle = "Use phone's IR emitter to wake TV from deep standby",
                    checked = settings.irFallbackEnabled,
                    onCheckedChange = { enabled ->
                        haptics.tap()
                        onToggleIrFallback(enabled)
                    }
                )

                FilledTonalButton(
                    onClick = {
                        haptics.confirm()
                        onTriggerIrPower()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Send IR Power Pulse Now")
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.tap()
                        onDismiss()
                        onOpenDevicePicker()
                    },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Manage & Switch TVs",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Discover nearby TVs, pair new devices, or connect by IP",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
