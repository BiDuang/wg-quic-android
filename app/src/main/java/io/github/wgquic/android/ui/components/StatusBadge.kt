package io.github.wgquic.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.wgquic.android.R
import io.github.wgquic.android.model.ConnectionState
import io.github.wgquic.android.ui.theme.StatusConnectedDark
import io.github.wgquic.android.ui.theme.StatusConnectedLight
import io.github.wgquic.android.ui.theme.StatusConnectingDark
import io.github.wgquic.android.ui.theme.StatusConnectingLight

@Composable
fun StatusBadge(
    state: ConnectionState,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val (labelRes, dotColor, containerColor) = when (state) {
        ConnectionState.CONNECTED -> Triple(
            R.string.state_connected,
            if (dark) StatusConnectedDark else StatusConnectedLight,
            (if (dark) StatusConnectedDark else StatusConnectedLight).copy(alpha = 0.14f),
        )
        ConnectionState.CONNECTING -> Triple(
            R.string.state_connecting,
            if (dark) StatusConnectingDark else StatusConnectingLight,
            (if (dark) StatusConnectingDark else StatusConnectingLight).copy(alpha = 0.16f),
        )
        ConnectionState.DISCONNECTING -> Triple(
            R.string.state_disconnecting,
            if (dark) StatusConnectingDark else StatusConnectingLight,
            (if (dark) StatusConnectingDark else StatusConnectingLight).copy(alpha = 0.16f),
        )
        ConnectionState.ERROR -> Triple(
            R.string.state_error,
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.errorContainer,
        )
        ConnectionState.DISCONNECTED -> Triple(
            R.string.state_disconnected,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceVariant,
        )
    }

    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelMedium,
                color = dotColor,
            )
        }
    }
}
