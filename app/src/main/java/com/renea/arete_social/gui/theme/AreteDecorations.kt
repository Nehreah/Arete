package com.renea.arete_social.gui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.floor

/** Decorative pixel corners only. No touch handling, allocation of bitmaps or semantics. */
internal fun Modifier.pixelCorners(color: Color): Modifier = drawWithContent {
    drawContent()
    val unit = floor(AreteDimens.pixelUnit.toPx()).coerceAtLeast(1f)
    val inset = unit * 2
    if (size.width >= unit * 16 && size.height >= unit * 16) {
        for (right in 0..1) {
            for (bottom in 0..1) {
                for (index in 0..2) {
                    val x = inset + index * unit
                    val y = inset + (2 - index) * unit
                    drawRect(
                        color = color,
                        topLeft = Offset(
                            if (right == 1) size.width - x - unit else x,
                            if (bottom == 1) size.height - y - unit else y
                        ),
                        size = Size(unit, unit)
                    )
                }
            }
        }
    }
}

/** Presentation only. The caller decides if a list is empty and owns any action. */
@Composable
internal fun AreteIllustratedEmptyState(
    @DrawableRes illustration: Int,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    RadarCard(modifier = modifier.pixelCorners(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PixelArtImage(illustration, Modifier.size(104.dp), ContentScale.Fit)
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) RadarButton(actionLabel, onAction)
        }
    }
}
