package com.renea.arete_social.gui.mensajeria

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** Presentation only; callers own click actions and connection state. */
@Composable
internal fun ChatIcon(@DrawableRes resource: Int, description: String? = null,
    modifier: Modifier = Modifier.size(20.dp), tint: Color = MaterialTheme.colorScheme.onSurface) {
    Icon(painter = painterResource(resource), contentDescription = description, modifier = modifier, tint = tint)
}
