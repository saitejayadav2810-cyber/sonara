package com.sonora.audio.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathData
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.unit.dp

/**
 * Icons the bundled material-icons-core set does not carry, drawn as
 * vectors in the standard 24dp viewport (standard Material path data),
 * so they tint and size exactly like the stock icons.
 */
private fun icon(name: String, evenOdd: Boolean = false, path: List<PathNode>): ImageVector =
    ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = path,
            fill = SolidColor(Color.Black),
            pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
        )
    }.build()

val PauseIcon: ImageVector by lazy {
    icon("Pause", path = PathData {
        moveTo(6f, 4f); horizontalLineTo(10f); verticalLineTo(20f); horizontalLineTo(6f); close()
        moveTo(14f, 4f); horizontalLineTo(18f); verticalLineTo(20f); horizontalLineTo(14f); close()
    })
}

val SkipNextIcon: ImageVector by lazy {
    icon("SkipNext", path = PathData {
        moveTo(6f, 6f); lineTo(14.5f, 12f); lineTo(6f, 18f); close()
        moveTo(16f, 6f); horizontalLineTo(18f); verticalLineTo(18f); horizontalLineTo(16f); close()
    })
}

val SkipPreviousIcon: ImageVector by lazy {
    icon("SkipPrevious", path = PathData {
        moveTo(6f, 6f); horizontalLineTo(8f); verticalLineTo(18f); horizontalLineTo(6f); close()
        moveTo(18f, 6f); lineTo(9.5f, 12f); lineTo(18f, 18f); close()
    })
}

val ShuffleIcon: ImageVector by lazy {
    icon("Shuffle", path = PathData {
        moveTo(10.59f, 9.17f)
        lineTo(5.41f, 4f); lineTo(4f, 5.41f); lineToRelative(5.17f, 5.17f); lineToRelative(1.42f, -1.41f)
        close()
        moveTo(14.5f, 4f)
        lineToRelative(2.04f, 2.04f); lineTo(4f, 18.59f); lineTo(5.41f, 20f)
        lineTo(17.96f, 7.46f); lineTo(20f, 9.5f); verticalLineTo(4f); close()
        moveToRelative(0.33f, 9.41f)
        lineToRelative(-1.41f, 1.41f); lineToRelative(3.13f, 3.13f); lineTo(14.5f, 20f)
        horizontalLineTo(20f); verticalLineTo(14.5f); lineToRelative(-2.04f, 2.04f); lineToRelative(-3.13f, -3.13f)
        close()
    })
}

val RepeatIcon: ImageVector by lazy {
    icon("Repeat", path = PathData {
        moveTo(7f, 7f); horizontalLineTo(17f); verticalLineTo(10f); lineTo(21f, 6f); lineTo(17f, 2f)
        verticalLineTo(5f); horizontalLineTo(5f); verticalLineTo(11f); horizontalLineTo(7f); close()
        moveTo(17f, 17f); horizontalLineTo(7f); verticalLineTo(14f); lineTo(3f, 18f); lineTo(7f, 22f)
        verticalLineTo(19f); horizontalLineTo(19f); verticalLineTo(13f); horizontalLineTo(17f); close()
    })
}

val MusicNoteIcon: ImageVector by lazy {
    icon("MusicNote", path = PathData {
        moveTo(12f, 3f); verticalLineTo(10.55f)
        curveToRelative(-0.59f, -0.34f, -1.27f, -0.55f, -2f, -0.55f)
        curveToRelative(-2.21f, 0f, -4f, 1.79f, -4f, 4f)
        curveToRelative(0f, 2.21f, 1.79f, 4f, 4f, 4f)
        curveToRelative(2.21f, 0f, 4f, -1.79f, 4f, -4f)
        verticalLineTo(7f); horizontalLineTo(18f); verticalLineTo(3f); close()
    })
}

val AlbumIcon: ImageVector by lazy {
    icon("Album", evenOdd = true, path = PathData {
        moveTo(12f, 2f)
        curveToRelative(-5.52f, 0f, -10f, 4.48f, -10f, 10f)
        curveToRelative(0f, 5.52f, 4.48f, 10f, 10f, 10f)
        curveToRelative(5.52f, 0f, 10f, -4.48f, 10f, -10f)
        curveToRelative(0f, -5.52f, -4.48f, -10f, -10f, -10f)
        close()
        moveTo(12f, 16.5f)
        curveToRelative(-2.49f, 0f, -4.5f, -2.01f, -4.5f, -4.5f)
        curveToRelative(0f, -2.49f, 2.01f, -4.5f, 4.5f, -4.5f)
        curveToRelative(2.49f, 0f, 4.5f, 2.01f, 4.5f, 4.5f)
        curveToRelative(0f, 2.49f, -2.01f, 4.5f, -4.5f, 4.5f)
        close()
        moveTo(12f, 10.5f)
        curveToRelative(-0.83f, 0f, -1.5f, 0.67f, -1.5f, 1.5f)
        curveToRelative(0f, 0.83f, 0.67f, 1.5f, 1.5f, 1.5f)
        curveToRelative(0.83f, 0f, 1.5f, -0.67f, 1.5f, -1.5f)
        curveToRelative(0f, -0.83f, -0.67f, -1.5f, -1.5f, -1.5f)
        close()
    })
}

val FolderIcon: ImageVector by lazy {
    icon("Folder", path = PathData {
        moveTo(10f, 4f); horizontalLineTo(4f)
        curveToRelative(-1.1f, 0f, -1.99f, 0.9f, -1.99f, 2f)
        lineTo(2f, 18f)
        curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
        horizontalLineTo(20f)
        curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
        verticalLineTo(8f)
        curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
        horizontalLineTo(12f)
        close()
    })
}

val ClockIcon: ImageVector by lazy {
    icon("Clock", evenOdd = true, path = PathData {
        moveTo(12f, 2f)
        curveToRelative(-5.5f, 0f, -10f, 4.5f, -10f, 10f)
        curveToRelative(0f, 5.5f, 4.5f, 10f, 10f, 10f)
        curveToRelative(5.5f, 0f, 10f, -4.5f, 10f, -10f)
        curveToRelative(0f, -5.5f, -4.5f, -10f, -10f, -10f)
        close()
        moveTo(16.2f, 16.2f)
        lineTo(11f, 13f); verticalLineTo(7f); horizontalLineTo(12.5f); verticalLineTo(12.2f)
        lineToRelative(4.5f, 2.7f); close()
    })
}

val GridIcon: ImageVector by lazy {
    icon("Grid", path = PathData {
        moveTo(4f, 4f); horizontalLineTo(11f); verticalLineTo(11f); horizontalLineTo(4f); close()
        moveTo(13f, 4f); horizontalLineTo(20f); verticalLineTo(11f); horizontalLineTo(13f); close()
        moveTo(4f, 13f); horizontalLineTo(11f); verticalLineTo(20f); horizontalLineTo(4f); close()
        moveTo(13f, 13f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(13f); close()
    })
}

val DragHandleIcon: ImageVector by lazy {
    icon("DragHandle", path = PathData {
        moveTo(3f, 18f); horizontalLineTo(21f); verticalLineTo(16f); horizontalLineTo(3f); close()
        moveTo(3f, 13f); horizontalLineTo(21f); verticalLineTo(11f); horizontalLineTo(3f); close()
        moveTo(3f, 8f); horizontalLineTo(21f); verticalLineTo(6f); horizontalLineTo(3f); close()
    })
}

val EqIcon: ImageVector by lazy {
    // Graphic-eq style vertical bars of different heights.
    icon("Equalizer", path = PathData {
        moveTo(4f, 6f); horizontalLineTo(7f); verticalLineTo(18f); horizontalLineTo(4f); close()
        moveTo(10.5f, 3f); horizontalLineTo(13.5f); verticalLineTo(21f); horizontalLineTo(10.5f); close()
        moveTo(17f, 9f); horizontalLineTo(20f); verticalLineTo(15f); horizontalLineTo(17f); close()
    })
}

val LyricsIcon: ImageVector by lazy {
    // Speech-bubble-with-lines (lyrics/subject icon approximation).
    icon("Lyrics", path = PathData {
        moveTo(4f, 3f); horizontalLineTo(20f)
        curveToRelative(1.1f, 0f, 2f, 0.9f, 2f, 2f)
        verticalLineTo(16f)
        curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f)
        horizontalLineTo(8f); lineTo(3f, 22f); verticalLineTo(5f)
        curveToRelative(0f, -1.1f, 0.45f, -2f, 1f, -2f)
        close()
        moveTo(7f, 8f); horizontalLineTo(17f); verticalLineTo(10f); horizontalLineTo(7f); close()
        moveTo(7f, 12f); horizontalLineTo(14f); verticalLineTo(14f); horizontalLineTo(7f); close()
    })
}

val DownloadIcon: ImageVector by lazy {
    icon("Download", path = PathData {
        moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(3f); horizontalLineTo(9f)
        verticalLineTo(9f); horizontalLineTo(5f); lineTo(12f, 16f); close()
        moveTo(5f, 18f); verticalLineTo(20f); horizontalLineTo(19f); verticalLineTo(18f); close()
    })
}

val HeadphonesIcon: ImageVector by lazy {
    icon("Headphones", path = PathData {
        moveTo(12f, 3f)
        curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
        lineTo(3f, 19f)
        curveTo(3f, 20.66f, 4.34f, 22f, 6f, 22f)
        lineTo(9f, 22f)
        lineTo(9f, 14f)
        lineTo(5f, 14f)
        lineTo(5f, 12f)
        curveTo(5f, 8.13f, 8.13f, 5f, 12f, 5f)
        curveTo(15.87f, 5f, 19f, 8.13f, 19f, 12f)
        lineTo(19f, 14f)
        lineTo(15f, 14f)
        lineTo(15f, 22f)
        lineTo(18f, 22f)
        curveTo(19.66f, 22f, 21f, 20.66f, 21f, 19f)
        lineTo(21f, 12f)
        curveTo(21f, 7.03f, 16.97f, 3f, 12f, 3f)
        close()
    })
}
