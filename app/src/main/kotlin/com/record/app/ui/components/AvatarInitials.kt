package com.record.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.semanticColors
import kotlin.math.abs

@Composable
fun AvatarInitials(
    name: String,
    size: Dp = Size.avatarLarge,
    modifier: Modifier = Modifier
) {
    val tones = MaterialTheme.semanticColors.avatarTones
    val colorIndex = remember(name, tones.size) {
        abs(name.fold(0) { acc, c -> acc + c.code }) % tones.size
    }
    val tone = tones[colorIndex]
    val initials = remember(name) {
        name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .take(2)
            .ifEmpty { "?" }
    }
    val textStyle = when {
        size >= Size.avatarLarge -> MaterialTheme.typography.titleMedium
        size >= Size.avatarMedium -> MaterialTheme.typography.titleSmall
        else -> MaterialTheme.typography.labelLarge
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(tone.container)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = tone.content,
            style = textStyle.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false
        )
    }
}
