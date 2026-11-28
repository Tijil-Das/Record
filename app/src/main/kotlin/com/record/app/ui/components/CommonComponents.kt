package com.record.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.record.app.data.FileRepository
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.NameNormalizer
import com.record.app.ui.StudentStatus
import com.record.app.ui.StudentUiState
import com.record.app.ui.theme.AppIcons
import com.record.app.ui.theme.CameraColors
import com.record.app.ui.theme.Elevation
import com.record.app.ui.theme.Motion
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.pressScale
import com.record.app.ui.theme.semanticColors
import java.io.File

/**
 * Centers content and constrains reading/form width on medium and expanded screens.
 */
@Composable
fun ResponsiveContainer(
    maxWidth: Dp = Size.maxContentWidth,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = maxWidth),
            content = content
        )
    }
}

/**
 * Flexible top app bar that expands cleanly at large font scales without clipping title or subtitle.
 */
@Composable
fun AppTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    isScrolled: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    val context = LocalContext.current
    val reduceMotion = remember { areAnimationsReduced(context) }
    val targetColor = if (isScrolled) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.background
    }
    val containerColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = Motion.effects(if (reduceMotion) 0 else Motion.Fast),
        label = "topBarColor"
    )

    Surface(color = containerColor) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .heightIn(min = Size.topBarMinHeight)
                    .padding(horizontal = Space.sm, vertical = Space.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(Size.touchTarget)
                    ) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (leading != null) {
                    Spacer(Modifier.width(Space.xs))
                    leading()
                    Spacer(Modifier.width(Space.md))
                } else if (onBack == null) {
                    Spacer(Modifier.width(Space.md))
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = Space.xs)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (actions != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions
                    )
                }
            }
            if (isScrolled) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    thickness = Size.divider
                )
            }
        }
    }
}

@Composable
fun AppPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    minHeight: Dp = Size.primaryCtaMinHeight,
    leadingIcon: Painter? = null,
    trailingIcon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary
) {
    val context = LocalContext.current
    val reduceMotion = remember { areAnimationsReduced(context) }
    val interactionSource = remember { MutableInteractionSource() }
    val scaleMod = if (reduceMotion) Modifier else Modifier.pressScale(interactionSource, enabled && !isLoading)

    Button(
        onClick = { if (!isLoading) onClick() },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(Radius.md),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        contentPadding = PaddingValues(horizontal = Space.lg, vertical = Space.md),
        modifier = modifier
            .heightIn(min = minHeight)
            .then(scaleMod)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(Size.iconSmall),
                color = contentColor,
                strokeWidth = Size.borderThick
            )
        } else {
            if (leadingIcon != null) {
                Icon(
                    painter = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(Size.iconSmall)
                )
                Spacer(Modifier.width(Space.sm))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (trailingIcon != null) {
                Spacer(Modifier.width(Space.sm))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(Size.iconSmall)
                )
            }
        }
    }
}

@Composable
fun AppSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingPainter: Painter? = null
) {
    val context = LocalContext.current
    val reduceMotion = remember { areAnimationsReduced(context) }
    val interactionSource = remember { MutableInteractionSource() }
    val scaleMod = if (reduceMotion) Modifier else Modifier.pressScale(interactionSource, enabled)

    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(Radius.md),
        contentPadding = PaddingValues(horizontal = Space.lg, vertical = Space.sm),
        modifier = modifier
            .heightIn(min = Size.buttonMinHeight)
            .then(scaleMod)
    ) {
        if (leadingPainter != null) {
            Icon(
                painter = leadingPainter,
                contentDescription = null,
                modifier = Modifier.size(Size.iconSmall)
            )
            Spacer(Modifier.width(Space.sm))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
fun AppOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingPainter: Painter? = null,
    leadingIcon: ImageVector? = null,
    contentColor: Color = MaterialTheme.colorScheme.primary,
    borderColor: Color = MaterialTheme.colorScheme.outline
) {
    val context = LocalContext.current
    val reduceMotion = remember { areAnimationsReduced(context) }
    val interactionSource = remember { MutableInteractionSource() }
    val scaleMod = if (reduceMotion) Modifier else Modifier.pressScale(interactionSource, enabled)

    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(Radius.md),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor),
        border = BorderStroke(Size.border, if (enabled) borderColor else borderColor.copy(alpha = 0.38f)),
        contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.sm),
        modifier = modifier
            .heightIn(min = Size.buttonMinHeight)
            .then(scaleMod)
    ) {
        if (leadingPainter != null) {
            Icon(
                painter = leadingPainter,
                contentDescription = null,
                modifier = Modifier.size(Size.iconSmall)
            )
            Spacer(Modifier.width(Space.sm))
        } else if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(Size.iconSmall)
            )
            Spacer(Modifier.width(Space.sm))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.semanticColors.cardSurface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val reduceMotion = remember { areAnimationsReduced(context) }

    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val scaleMod = if (reduceMotion) Modifier else Modifier.pressScale(interactionSource)
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            shape = RoundedCornerShape(Radius.lg),
            color = containerColor,
            tonalElevation = Elevation.none,
            shadowElevation = Elevation.none,
            modifier = modifier
                .fillMaxWidth()
                .then(scaleMod)
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            shape = RoundedCornerShape(Radius.lg),
            color = containerColor,
            tonalElevation = Elevation.none,
            shadowElevation = Elevation.none,
            modifier = modifier.fillMaxWidth()
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    isError: Boolean = false,
    errorText: String? = null,
    warningText: String? = null,
    helperText: String? = null,
    leadingIcon: ImageVector? = null,
    clearContentDescription: String = "Clear",
    showClearButton: Boolean = true,
    extraTrailing: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val hasError = isError || !errorText.isNullOrBlank()
    val hasWarning = !hasError && !warningText.isNullOrBlank()
    val semantic = MaterialTheme.semanticColors

    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            isError = hasError,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            shape = RoundedCornerShape(Radius.md),
            leadingIcon = leadingIcon?.let { icon ->
                { Icon(imageVector = icon, contentDescription = null) }
            },
            trailingIcon = if ((showClearButton && value.isNotEmpty()) || extraTrailing != null) {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showClearButton && value.isNotEmpty()) {
                            IconButton(
                                onClick = { onValueChange("") },
                                modifier = Modifier.size(Size.touchTarget)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = clearContentDescription
                                )
                            }
                        }
                        extraTrailing?.invoke()
                    }
                }
            } else null,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedBorderColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Size.textFieldMinHeight)
        )

        val message = errorText ?: warningText ?: helperText
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(Space.xs))
            Row(
                modifier = Modifier.padding(horizontal = Space.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasError) {
                    Icon(
                        imageVector = AppIcons.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(Size.iconTiny)
                    )
                    Spacer(Modifier.width(Space.xs))
                } else if (hasWarning) {
                    Icon(
                        imageVector = AppIcons.Info,
                        contentDescription = null,
                        tint = semantic.warning,
                        modifier = Modifier.size(Size.iconTiny)
                    )
                    Spacer(Modifier.width(Space.xs))
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        hasError -> MaterialTheme.colorScheme.error
                        hasWarning -> semantic.warning
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@Composable
fun AppNoticeBanner(
    message: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    icon: ImageVector? = AppIcons.Info,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(Radius.md),
        color = containerColor,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = Space.lg,
                    end = if (onDismiss != null) Space.xs else Space.lg,
                    top = Space.sm,
                    bottom = Space.sm
                )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(Size.iconSmall)
                    )
                    Spacer(Modifier.width(Space.md))
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (onDismiss != null) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(Size.touchTarget)
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "Dismiss",
                            tint = contentColor,
                            modifier = Modifier.size(Size.iconSmall)
                        )
                    }
                }
            }
            if (actionLabel != null && onAction != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onAction,
                        modifier = Modifier.heightIn(min = Size.touchTarget)
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(Space.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Size.iconHero)
            )
            Spacer(Modifier.height(Space.lg))
        } else if (iconPainter != null) {
            Icon(
                painter = iconPainter,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Size.iconHero)
            )
            Spacer(Modifier.height(Space.lg))
        }

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(Space.xs))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Space.lg))
            AppOutlinedButton(
                text = actionLabel,
                onClick = onAction
            )
        }
    }
}

/**
 * Places two secondary buttons side by side on standard text scales and stacks them
 * full-width when font scaling or narrow width would squeeze labels.
 */
@Composable
fun AdaptiveButtonPair(
    modifier: Modifier = Modifier,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val stackVertically = fontScale >= 1.4f || maxWidth < Size.avatarLarge * 7
        if (stackVertically) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Space.sm)
            ) {
                first(Modifier.fillMaxWidth())
                second(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.sm)
            ) {
                first(Modifier.weight(1f))
                second(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun ErrorState(
    title: String,
    description: String,
    retryLabel: String = "Try again",
    onRetry: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(Radius.lg),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(Space.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = AppIcons.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(Size.iconSmall)
                )
                Spacer(Modifier.width(Space.sm))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Spacer(Modifier.height(Space.xs))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(Modifier.height(Space.md))
            if (secondaryLabel != null && onSecondary != null) {
                AdaptiveButtonPair(
                    first = { itemModifier ->
                        AppOutlinedButton(
                            text = retryLabel,
                            onClick = onRetry,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            borderColor = MaterialTheme.colorScheme.error,
                            modifier = itemModifier
                        )
                    },
                    second = { itemModifier ->
                        AppPrimaryButton(
                            text = secondaryLabel,
                            onClick = onSecondary,
                            minHeight = Size.buttonMinHeight,
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                            modifier = itemModifier
                        )
                    }
                )
            } else {
                AppOutlinedButton(
                    text = retryLabel,
                    onClick = onRetry,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    borderColor = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun LoadingSkeleton(
    rowCount: Int = 8,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg)
    ) {
        repeat(rowCount) { index ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Size.listRowMinHeight),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(Size.skeletonCircle)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                )
                Spacer(Modifier.width(Space.md))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Box(
                        modifier = Modifier
                            .height(Size.skeletonLineHeight)
                            .fillMaxWidth(if (index % 2 == 0) 0.55f else 0.42f)
                            .clip(RoundedCornerShape(Radius.xs))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                    )
                    Box(
                        modifier = Modifier
                            .height(Space.md)
                            .fillMaxWidth(0.32f)
                            .clip(RoundedCornerShape(Radius.xs))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    )
                }
            }
        }
    }
}

@Composable
fun StatusIndicator(status: StudentStatus, modifier: Modifier = Modifier) {
    val semantic = MaterialTheme.semanticColors
    val label = when (status) {
        StudentStatus.Done -> "Recorded"
        StudentStatus.Partial -> "Partially recorded"
        StudentStatus.NotStarted -> "Not started"
    }

    when (status) {
        StudentStatus.Done -> {
            Box(
                modifier = modifier
                    .size(Size.statusBadge)
                    .clip(CircleShape)
                    .background(semantic.success)
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    tint = semantic.onSuccess,
                    modifier = Modifier.size(Size.iconTiny)
                )
            }
        }
        StudentStatus.Partial -> {
            val amber = semantic.warningIndicator
            val outlineColor = MaterialTheme.colorScheme.outline
            Canvas(
                modifier = modifier
                    .size(Size.statusBadge)
                    .semantics { contentDescription = label }
            ) {
                val strokeWidth = Size.borderThick.toPx()
                drawCircle(
                    color = outlineColor,
                    style = Stroke(width = strokeWidth)
                )
                drawArc(
                    color = amber,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = true
                )
            }
        }
        StudentStatus.NotStarted -> {
            Box(
                modifier = modifier
                    .size(Size.statusBadge)
                    .clip(CircleShape)
                    .border(Size.borderThick, MaterialTheme.colorScheme.outline, CircleShape)
                    .semantics { contentDescription = label }
            )
        }
    }
}

@Composable
fun PhotoViewerDialog(
    studentName: String,
    photos: List<String>,
    initialIndex: Int,
    folderOverride: File? = null,
    onDeletePhoto: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, (photos.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { photos.size })
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CameraColors.Backdrop)
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val photoName = photos[page]
                val photoFile = File(folderOverride ?: FileRepository.studentFolder(studentName), photoName)
                var scale by remember(photoName) { mutableFloatStateOf(1f) }
                var offset by remember(photoName) { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(photoName) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(photoName) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                if (newScale > 1f) {
                                    offset += pan
                                } else {
                                    offset = Offset.Zero
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(photoFile)
                            .crossfade(true)
                            .build(),
                        contentDescription = "Photo ${page + 1} of ${photos.size}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = Space.lg, vertical = Space.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(Size.touchTarget)
                        .background(CameraColors.Scrim, CircleShape)
                ) {
                    Icon(AppIcons.Close, contentDescription = "Close viewer", tint = CameraColors.OnOverlay)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = Space.sm),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} of ${photos.size}",
                        color = CameraColors.OnOverlay,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .background(CameraColors.Scrim, RoundedCornerShape(Radius.lg))
                            .padding(horizontal = Space.md, vertical = Space.xs)
                    )
                }

                IconButton(
                    onClick = {
                        val currentPhoto = photos.getOrNull(pagerState.currentPage)
                        if (currentPhoto != null) {
                            onDeletePhoto(currentPhoto)
                        }
                    },
                    modifier = Modifier
                        .size(Size.touchTarget)
                        .background(CameraColors.Scrim, CircleShape)
                ) {
                    Icon(AppIcons.Delete, contentDescription = "Delete photo", tint = CameraColors.OnOverlay)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentPickerBottomSheet(
    students: List<StudentUiState>,
    currentStudentName: String? = null,
    onSelect: (String) -> Unit,
    onQuickAddAndStart: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(students, query) {
        if (query.isBlank()) students
        else {
            val q = query.trim().lowercase()
            students.filter { it.name.lowercase().contains(q) }
        }
    }
    val candidate = remember(query) { NameNormalizer.normalizeForDisplay(query) }
    val existingNames = remember(students) { students.map { it.name } }
    val canQuickAdd = remember(candidate, existingNames, onQuickAddAndStart) {
        onQuickAddAndStart != null &&
            candidate.isNotBlank() &&
            candidate.length <= 80 &&
            !candidate.equals("Miscellaneous", ignoreCase = true) &&
            !DuplicateChecker.isDuplicate(candidate, existingNames) &&
            !DuplicateChecker.wouldCollideFolder(candidate, existingNames)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.semanticColors.cardSurface,
        shape = RoundedCornerShape(topStart = Radius.xxl, topEnd = Radius.xxl)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = Size.pickerSheetMaxHeight)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = Space.lg)
        ) {
            Text(
                text = if (onQuickAddAndStart != null) "Switch or add student" else "Pick a student",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(Space.md))
            AppTextField(
                value = query,
                onValueChange = { if (it.length <= 80) query = it },
                label = if (onQuickAddAndStart != null) "Search or add name" else "Search name",
                leadingIcon = AppIcons.Search,
                clearContentDescription = "Clear search",
                keyboardOptions = KeyboardOptions(
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = {
                    when {
                        filtered.size == 1 -> {
                            onSelect(filtered.first().name)
                            onDismiss()
                        }
                        canQuickAdd && onQuickAddAndStart != null -> {
                            onQuickAddAndStart(candidate)
                            onDismiss()
                        }
                    }
                })
            )

            if (canQuickAdd && onQuickAddAndStart != null) {
                Spacer(Modifier.height(Space.sm))
                AppOutlinedButton(
                    text = "Add & start \"$candidate\"",
                    onClick = {
                        onQuickAddAndStart(candidate)
                        onDismiss()
                    },
                    leadingIcon = AppIcons.Add,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(Space.sm))

            if (filtered.isEmpty()) {
                EmptyState(
                    title = if (canQuickAdd) "Not in list yet" else "No matching students",
                    description = if (canQuickAdd) "Tap above to add \"$candidate\" and start right away."
                    else "Try a different name or clear the search.",
                    actionLabel = if (!canQuickAdd && query.isNotEmpty()) "Clear search" else null,
                    onAction = if (!canQuickAdd && query.isNotEmpty()) { { query = "" } } else null
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = Space.xl)
                ) {
                    itemsIndexed(filtered, key = { _, it -> it.name }) { index, student ->
                        val isCurrent = student.name == currentStudentName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radius.md))
                                .clickable {
                                    onSelect(student.name)
                                    onDismiss()
                                }
                                .heightIn(min = Size.listRowMinHeight)
                                .padding(horizontal = Space.sm, vertical = Space.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarInitials(name = student.name, size = Size.avatarMedium)
                            Spacer(Modifier.width(Space.md))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = student.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isCurrent) {
                                    Text(
                                        text = "Current",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                }
                            }
                            Spacer(Modifier.width(Space.sm))
                            StatusIndicator(status = student.status)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ErrorAlertDialog(
    message: String,
    details: String?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Radius.xxl),
        title = { Text("Could not complete action") },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        },
        dismissButton = {
            if (!details.isNullOrBlank()) {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Error details", details))
                    onDismiss()
                }) {
                    Text("Copy details")
                }
            }
        }
    )
}

fun HapticFeedback.performIfEnabled(enabled: Boolean, type: HapticFeedbackType = HapticFeedbackType.TextHandleMove) {
    if (enabled) performHapticFeedback(type)
}

fun areAnimationsReduced(context: Context): Boolean {
    return try {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale == 0f
    } catch (_: Exception) {
        false
    }
}
