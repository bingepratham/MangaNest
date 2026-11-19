package com.example.manhwanest.ui.skeleton

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.manhwanest.ui.theme.AppColors
import com.example.manhwanest.ui.theme.Radii

/**
 * Shown in place of one section that failed to load, so a single failure never blanks the screen.
 * [fillHeight] is true for the hero, whose host has a fixed height.
 */
@Composable
fun SectionError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false
) {
    val outer = if (fillHeight) modifier.fillMaxSize() else modifier.fillMaxWidth()
    Box(
        outer.padding(horizontal = 20.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = (if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .heightIn(min = 120.dp),
            shape = Radii.card,
            color = AppColors.Surface,
            border = BorderStroke(1.dp, AppColors.Stroke)
        ) {
            Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
            ) {
                Text(
                    "Couldn't load this section",
                    color = AppColors.TextPrimary,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    message,
                    color = AppColors.TextSecondary,
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRetry,
                    modifier = Modifier.padding(top = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Orange,
                        contentColor = AppColors.TextPrimary
                    )
                ) { Text("Retry") }
            }
        }
    }
}
