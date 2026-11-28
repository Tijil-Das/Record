package com.record.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Unified 24dp rounded-stroke outlined icon system used across all screens.
 * Matches the custom vector drawables in res/drawable for visual consistency.
 */
object AppIcons {

    val ArrowBack: ImageVector by lazy {
        outlinedIcon(
            name = "ArrowBack",
            pathData = "M19,12 H5 M12,19 L5,12 L12,5",
            autoMirror = true
        )
    }

    val ArrowForward: ImageVector by lazy {
        outlinedIcon(
            name = "ArrowForward",
            pathData = "M5,12 H19 M12,5 L19,12 L12,19",
            autoMirror = true
        )
    }

    val Add: ImageVector by lazy {
        outlinedIcon(
            name = "Add",
            pathData = "M12,5 V19 M5,12 H19"
        )
    }

    val Check: ImageVector by lazy {
        outlinedIcon(
            name = "Check",
            pathData = "M5,12.5 L9.5,17 L19,7.5"
        )
    }

    val CheckCircle: ImageVector by lazy {
        outlinedIcon(
            name = "CheckCircle",
            pathData = "M12,3 A9,9 0 1,0 12,21 A9,9 0 1,0 12,3 Z M8.5,12.2 L10.8,14.5 L15.5,9.5"
        )
    }

    val Close: ImageVector by lazy {
        outlinedIcon(
            name = "Close",
            pathData = "M18,6 L6,18 M6,6 L18,18"
        )
    }

    val Delete: ImageVector by lazy {
        outlinedIcon(
            name = "Delete",
            pathData = "M3,6 H21 M8,6 V4 A1.5,1.5 0 0,1 9.5,2.5 H14.5 A1.5,1.5 0 0,1 16,4 V6 M19,6 V19 A2,2 0 0,1 17,21 H7 A2,2 0 0,1 5,19 V6 M10,11 V16 M14,11 V16"
        )
    }

    val Edit: ImageVector by lazy {
        outlinedIcon(
            name = "Edit",
            pathData = "M16.86,3.49 A2.12,2.12 0 0,1 19.86,6.49 L7.5,18.85 L3,20 L4.15,15.5 Z M14.5,5.85 L17.5,8.85"
        )
    }

    val Email: ImageVector by lazy {
        outlinedIcon(
            name = "Email",
            pathData = "M4,5 H20 A2,2 0 0,1 22,7 V17 A2,2 0 0,1 20,19 H4 A2,2 0 0,1 2,17 V7 A2,2 0 0,1 4,5 Z M2.5,7.5 L12,13.5 L21.5,7.5"
        )
    }

    val Info: ImageVector by lazy {
        iconWithDot(
            name = "Info",
            strokePathData = "M12,3 A9,9 0 1,0 12,21 A9,9 0 1,0 12,3 Z M12,16 V11.5",
            dotPathData = "M12,8.2 m-1.1,0 a1.1,1.1 0 1,0 2.2,0 a1.1,1.1 0 1,0 -2.2,0"
        )
    }

    val ChevronDown: ImageVector by lazy {
        outlinedIcon(
            name = "ChevronDown",
            pathData = "M6,9 L12,15 L18,9"
        )
    }

    val MoreVert: ImageVector by lazy {
        filledIcon(
            name = "MoreVert",
            pathData = "M12,5.5 m-1.35,0 a1.35,1.35 0 1,0 2.7,0 a1.35,1.35 0 1,0 -2.7,0 " +
                "M12,12 m-1.35,0 a1.35,1.35 0 1,0 2.7,0 a1.35,1.35 0 1,0 -2.7,0 " +
                "M12,18.5 m-1.35,0 a1.35,1.35 0 1,0 2.7,0 a1.35,1.35 0 1,0 -2.7,0"
        )
    }

    val Phone: ImageVector by lazy {
        outlinedIcon(
            name = "Phone",
            pathData = "M22,16.92 V19.92 A2,2 0 0,1 19.82,21.92 A19.79,19.79 0 0,1 11.19,18.85 " +
                "A19.5,19.5 0 0,1 5.19,12.85 A19.79,19.79 0 0,1 2.12,4.18 A2,2 0 0,1 4.11,2 H7.11 " +
                "A2,2 0 0,1 9.11,3.72 C9.24,4.68 9.47,5.62 9.81,6.53 A2,2 0 0,1 9.36,8.64 L8.09,9.91 " +
                "A16,16 0 0,0 14.09,15.91 L15.36,14.64 A2,2 0 0,1 17.47,14.19 C18.38,14.53 19.32,14.76 20.28,14.89 " +
                "A2,2 0 0,1 22,16.92 Z"
        )
    }

    val PlayArrow: ImageVector by lazy {
        filledIcon(
            name = "PlayArrow",
            pathData = "M8.2,6.25 A1.1,1.1 0 0,1 9.88,5.32 L18.58,10.72 A1.5,1.5 0 0,1 18.58,13.28 L9.88,18.68 A1.1,1.1 0 0,1 8.2,17.75 Z"
        )
    }

    val Refresh: ImageVector by lazy {
        outlinedIcon(
            name = "Refresh",
            pathData = "M21,12 A9,9 0 1,1 18.36,5.64 L21,8 M21,3.5 V8.5 H16"
        )
    }

    val Search: ImageVector by lazy {
        outlinedIcon(
            name = "Search",
            pathData = "M10.5,4 A6.5,6.5 0 1,0 10.5,17 A6.5,6.5 0 1,0 10.5,4 Z M20,20 L15.1,15.1"
        )
    }

    val Settings: ImageVector by lazy {
        outlinedIcon(
            name = "Settings",
            pathData = "M12,9.2 A2.8,2.8 0 1,0 12,14.8 A2.8,2.8 0 1,0 12,9.2 Z " +
                "M20.73,10.08 C21.19,10.14 21.42,10.40 21.42,10.87 L21.42,13.13 " +
                "C21.42,13.60 21.19,13.86 20.73,13.92 L19.68,14.05 C19.21,14.10 18.92,14.28 18.79,14.59 " +
                "L18.63,14.97 C18.51,15.28 18.59,15.61 18.88,15.98 L19.53,16.82 " +
                "C19.82,17.19 19.79,17.53 19.46,17.86 L17.86,19.46 C17.53,19.79 17.19,19.82 16.82,19.53 " +
                "L15.98,18.88 C15.61,18.59 15.28,18.51 14.97,18.63 L14.59,18.79 " +
                "C14.28,18.92 14.10,19.21 14.05,19.68 L13.92,20.73 C13.86,21.19 13.60,21.42 13.13,21.42 " +
                "L10.87,21.42 C10.40,21.42 10.14,21.19 10.08,20.73 L9.95,19.68 " +
                "C9.90,19.21 9.72,18.92 9.41,18.79 L9.03,18.63 C8.72,18.51 8.39,18.59 8.02,18.88 " +
                "L7.18,19.53 C6.81,19.82 6.47,19.79 6.14,19.46 L4.54,17.86 " +
                "C4.21,17.53 4.18,17.19 4.47,16.82 L5.12,15.98 C5.41,15.61 5.49,15.28 5.37,14.97 " +
                "L5.21,14.59 C5.08,14.28 4.79,14.10 4.32,14.05 L3.27,13.92 " +
                "C2.81,13.86 2.58,13.60 2.58,13.13 L2.58,10.87 C2.58,10.40 2.81,10.14 3.27,10.08 " +
                "L4.32,9.95 C4.79,9.90 5.08,9.72 5.21,9.41 L5.37,9.03 " +
                "C5.49,8.72 5.41,8.39 5.12,8.02 L4.47,7.18 C4.18,6.81 4.21,6.47 4.54,6.14 " +
                "L6.14,4.54 C6.47,4.21 6.81,4.18 7.18,4.47 L8.02,5.12 " +
                "C8.39,5.41 8.72,5.49 9.03,5.37 L9.41,5.21 C9.72,5.08 9.90,4.79 9.95,4.32 " +
                "L10.08,3.27 C10.14,2.81 10.40,2.58 10.87,2.58 L13.13,2.58 " +
                "C13.60,2.58 13.86,2.81 13.92,3.27 L14.05,4.32 C14.10,4.79 14.28,5.08 14.59,5.21 " +
                "L14.97,5.37 C15.28,5.49 15.61,5.41 15.98,5.12 L16.82,4.47 " +
                "C17.19,4.18 17.53,4.21 17.86,4.54 L19.46,6.14 C19.79,6.47 19.82,6.81 19.53,7.18 " +
                "L18.88,8.02 C18.59,8.39 18.51,8.72 18.63,9.03 L18.79,9.41 " +
                "C18.92,9.72 19.21,9.90 19.68,9.95 Z"
        )
    }

    val Warning: ImageVector by lazy {
        iconWithDot(
            name = "Warning",
            strokePathData = "M10.29,3.86 L1.82,18 A2,2 0 0,0 3.53,21 H20.47 A2,2 0 0,0 22.18,18 L13.71,3.86 A2,2 0 0,0 10.29,3.86 Z M12,9.5 V13.5",
            dotPathData = "M12,17 m-1.1,0 a1.1,1.1 0 1,0 2.2,0 a1.1,1.1 0 1,0 -2.2,0"
        )
    }

    private fun outlinedIcon(
        name: String,
        pathData: String,
        autoMirror: Boolean = false
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror
    ).addPath(
        pathData = addPathNodes(pathData),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ).build()

    private fun iconWithDot(
        name: String,
        strokePathData: String,
        dotPathData: String
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes(strokePathData),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ).addPath(
        pathData = addPathNodes(dotPathData),
        fill = SolidColor(Color.Black)
    ).build()

    private fun filledIcon(
        name: String,
        pathData: String
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes(pathData),
        fill = SolidColor(Color.Black)
    ).build()
}
