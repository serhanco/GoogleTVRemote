package com.serhandemirel.googletvremote.ui.components

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serhandemirel.googletvremote.ui.theme.ConnectingAmber
import com.serhandemirel.googletvremote.ui.theme.PowerRed
import com.serhandemirel.googletvremote.ui.theme.PowerRedContainer

@Composable
fun WifiWarningBanner(
    isWifiEnabled: Boolean,
    isWifiConnected: Boolean,
    haptics: RemoteHaptics,
    modifier: Modifier = Modifier
) {
    val isReady = isWifiEnabled && isWifiConnected
    val context = LocalContext.current

    val accentColor = if (!isWifiEnabled) PowerRed else ConnectingAmber
    val containerColor = if (!isWifiEnabled) {
        PowerRedContainer.copy(alpha = 0.72f)
    } else {
        ConnectingAmber.copy(alpha = 0.16f)
    }
    val message = if (!isWifiEnabled) {
        "Wi-Fi kapalı — TV'ye bağlanmak için Wi-Fi'yi açın."
    } else {
        "Wi-Fi ağına bağlı değilsiniz — TV ile aynı ağa bağlanın."
    }
    val actionLabel = if (!isWifiEnabled) "Wi-Fi Aç" else "Wi-Fi Ayarları"

    AnimatedVisibility(
        visible = !isReady,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = containerColor,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WifiOff,
                    contentDescription = "Wi-Fi uyarısı",
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )

                Text(
                    text = message,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )

                FilledTonalButton(
                    onClick = {
                        haptics.tap()
                        val panelOpened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.Panel.ACTION_WIFI).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }.isSuccess
                        } else {
                            false
                        }
                        if (!panelOpened) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = accentColor.copy(alpha = 0.22f),
                        contentColor = accentColor
                    ),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}
