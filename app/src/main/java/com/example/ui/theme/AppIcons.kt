package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight subset of Material Rounded icons used by the app.
 * Replaces material-icons-extended (~11,400 unused icons / ~11MB APK).
 */
object AppIcons {

    private inline fun roundedIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()

    private inline fun ImageVector.Builder.iconPath(
        fillType: PathFillType = PathFillType.NonZero,
        pathBuilder: PathBuilder.() -> Unit
    ) {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = fillType,
            pathBuilder = pathBuilder
        )
    }

    val AutoFixHigh: ImageVector by lazy {
        roundedIcon("AutoFixHigh") {
            iconPath {
                moveTo(20.45f, 6f); lineToRelative(0.49f, -1.06f); lineTo(22f, 4.45f)
                curveToRelative(0.39f, -0.18f, 0.39f, -0.73f, 0f, -0.91f); lineToRelative(-1.06f, -0.49f); lineTo(20.45f, 2f)
                curveToRelative(-0.18f, -0.39f, -0.73f, -0.39f, -0.91f, 0f); lineToRelative(-0.49f, 1.06f); lineTo(18f, 3.55f)
                curveToRelative(-0.39f, 0.18f, -0.39f, 0.73f, 0f, 0.91f); lineToRelative(1.06f, 0.49f); lineTo(19.55f, 6f)
                curveTo(19.72f, 6.39f, 20.28f, 6.39f, 20.45f, 6f); close()
            }
            iconPath {
                moveTo(8.95f, 6f); lineToRelative(0.49f, -1.06f); lineToRelative(1.06f, -0.49f)
                curveToRelative(0.39f, -0.18f, 0.39f, -0.73f, 0f, -0.91f); lineTo(9.44f, 3.06f); lineTo(8.95f, 2f)
                curveTo(8.78f, 1.61f, 8.22f, 1.61f, 8.05f, 2f); lineTo(7.56f, 3.06f); lineTo(6.5f, 3.55f)
                curveToRelative(-0.39f, 0.18f, -0.39f, 0.73f, 0f, 0.91f); lineToRelative(1.06f, 0.49f); lineTo(8.05f, 6f)
                curveTo(8.22f, 6.39f, 8.78f, 6.39f, 8.95f, 6f); close()
            }
            iconPath {
                moveTo(19.55f, 13.5f); lineToRelative(-0.49f, 1.06f); lineTo(18f, 15.05f)
                curveToRelative(-0.39f, 0.18f, -0.39f, 0.73f, 0f, 0.91f); lineToRelative(1.06f, 0.49f); lineToRelative(0.49f, 1.06f)
                curveToRelative(0.18f, 0.39f, 0.73f, 0.39f, 0.91f, 0f); lineToRelative(0.49f, -1.06f); lineTo(22f, 15.95f)
                curveToRelative(0.39f, -0.18f, 0.39f, -0.73f, 0f, -0.91f); lineToRelative(-1.06f, -0.49f); lineToRelative(-0.49f, -1.06f)
                curveTo(20.28f, 13.11f, 19.72f, 13.11f, 19.55f, 13.5f); close()
            }
            iconPath {
                moveTo(17.71f, 9.12f); lineToRelative(-2.83f, -2.83f); curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineTo(2.29f, 17.46f); curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f); lineToRelative(2.83f, 2.83f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f); lineToRelative(11.17f, -11.17f); curveTo(18.1f, 10.15f, 18.1f, 9.51f, 17.71f, 9.12f)
                close(); moveTo(14.21f, 11.21f); lineToRelative(-1.41f, -1.41f)
                lineToRelative(1.38f, -1.38f); lineToRelative(1.41f, 1.41f); lineTo(14.21f, 11.21f)
                close()
            }
        }
    }

    val CalendarMonth: ImageVector by lazy {
        roundedIcon("CalendarMonth") {
            iconPath {
                moveTo(17f, 2f); curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); verticalLineToRelative(1f)
                horizontalLineTo(8f); verticalLineTo(3f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveTo(6f, 2.45f, 6f, 3f); verticalLineToRelative(1f); horizontalLineTo(5f)
                curveTo(3.89f, 4f, 3.01f, 4.9f, 3.01f, 6f); lineTo(3f, 20f); curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f)
                horizontalLineToRelative(14f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(6f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); horizontalLineToRelative(-1f); verticalLineTo(3f)
                curveTo(18f, 2.45f, 17.55f, 2f, 17f, 2f); close(); moveTo(19f, 20f)
                horizontalLineTo(5f); verticalLineTo(10f); horizontalLineToRelative(14f)
                verticalLineTo(20f); close(); moveTo(11f, 13f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f); reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(11f, 13.55f, 11f, 13f); close(); moveTo(7f, 13f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f); reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(7f, 13.55f, 7f, 13f); close(); moveTo(15f, 13f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f); reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(15f, 13.55f, 15f, 13f); close(); moveTo(11f, 17f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f); reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(11f, 17.55f, 11f, 17f); close(); moveTo(7f, 17f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f); reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(7f, 17.55f, 7f, 17f); close(); moveTo(15f, 17f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f); reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(15f, 17.55f, 15f, 17f); close()
            }
        }
    }

    val CheckCircleOutline: ImageVector by lazy {
        roundedIcon("CheckCircleOutline") {
            iconPath {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
                reflectiveCurveToRelative(10f, -4.48f, 10f, -10f); reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 20f); curveToRelative(-4.41f, 0f, -8f, -3.59f, -8f, -8f); reflectiveCurveToRelative(3.59f, -8f, 8f, -8f)
                reflectiveCurveToRelative(8f, 3.59f, 8f, 8f); reflectiveCurveToRelative(-3.59f, 8f, -8f, 8f); close()
                moveTo(15.88f, 8.29f); lineTo(10f, 14.17f); lineToRelative(-1.88f, -1.88f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f); curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f); lineToRelative(2.59f, 2.59f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f); lineTo(17.3f, 9.7f); curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.42f, 0f); close()
            }
        }
    }

    val CloudOff: ImageVector by lazy {
        roundedIcon("CloudOff") {
            iconPath {
                moveTo(24f, 15f); curveToRelative(0f, -2.64f, -2.05f, -4.78f, -4.65f, -4.96f); curveTo(18.67f, 6.59f, 15.64f, 4f, 12f, 4f)
                curveToRelative(-1.33f, 0f, -2.57f, 0.36f, -3.65f, 0.97f); lineToRelative(1.49f, 1.49f); curveTo(10.51f, 6.17f, 11.23f, 6f, 12f, 6f)
                curveToRelative(3.04f, 0f, 5.5f, 2.46f, 5.5f, 5.5f); verticalLineToRelative(0.5f); horizontalLineTo(19f)
                curveToRelative(1.66f, 0f, 3f, 1.34f, 3f, 3f); curveToRelative(0f, 0.99f, -0.48f, 1.85f, -1.21f, 2.4f); lineToRelative(1.41f, 1.41f)
                curveToRelative(1.09f, -0.92f, 1.8f, -2.27f, 1.8f, -3.81f); close(); moveTo(3.71f, 4.56f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f); lineToRelative(2.06f, 2.06f); horizontalLineToRelative(-0.42f)
                curveToRelative(-3.28f, 0.35f, -5.76f, 3.34f, -5.29f, 6.79f); curveTo(0.46f, 17.84f, 3.19f, 20f, 6.22f, 20f); horizontalLineToRelative(11.51f)
                lineToRelative(1.29f, 1.29f); curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f); curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineTo(5.12f, 4.56f); curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f); close()
                moveTo(6f, 18f); curveToRelative(-2.21f, 0f, -4f, -1.79f, -4f, -4f); reflectiveCurveToRelative(1.79f, -4f, 4f, -4f)
                horizontalLineToRelative(1.73f); lineToRelative(8f, 8f); horizontalLineTo(6f)
                close()
            }
        }
    }

    val ContentCopy: ImageVector by lazy {
        roundedIcon("ContentCopy") {
            iconPath {
                moveTo(15f, 20f); horizontalLineTo(5f); verticalLineTo(7f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); horizontalLineToRelative(0f); curveTo(3.45f, 6f, 3f, 6.45f, 3f, 7f)
                verticalLineToRelative(13f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(10f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f); verticalLineToRelative(0f); curveTo(16f, 20.45f, 15.55f, 20f, 15f, 20f)
                close(); moveTo(20f, 16f); verticalLineTo(4f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); horizontalLineTo(9f); curveTo(7.9f, 2f, 7f, 2.9f, 7f, 4f)
                verticalLineToRelative(12f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(9f)
                curveTo(19.1f, 18f, 20f, 17.1f, 20f, 16f); close(); moveTo(18f, 16f)
                horizontalLineTo(9f); verticalLineTo(4f); horizontalLineToRelative(9f)
                verticalLineTo(16f); close()
            }
        }
    }

    val ErrorOutline: ImageVector by lazy {
        roundedIcon("ErrorOutline") {
            iconPath {
                moveTo(12f, 7f); curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); verticalLineToRelative(4f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f); reflectiveCurveToRelative(-1f, -0.45f, -1f, -1f); lineTo(11f, 8f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); close(); moveTo(11.99f, 2f)
                curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.47f, 10f, 9.99f, 10f); curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close(); moveTo(12f, 20f)
                curveToRelative(-4.42f, 0f, -8f, -3.58f, -8f, -8f); reflectiveCurveToRelative(3.58f, -8f, 8f, -8f); reflectiveCurveToRelative(8f, 3.58f, 8f, 8f)
                reflectiveCurveToRelative(-3.58f, 8f, -8f, 8f); close(); moveTo(13f, 17f)
                horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f)
                verticalLineToRelative(2f); close()
            }
        }
    }

    val FactCheck: ImageVector by lazy {
        roundedIcon("FactCheck") {
            iconPath(fillType = PathFillType.EvenOdd) {
                moveTo(20f, 3f); horizontalLineTo(4f); curveTo(2.9f, 3f, 2f, 3.9f, 2f, 5f)
                verticalLineToRelative(14f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(16f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(5f); curveTo(22f, 3.9f, 21.1f, 3f, 20f, 3f)
                close(); moveTo(9f, 17f); horizontalLineTo(6f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); horizontalLineToRelative(3f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); curveTo(10f, 16.55f, 9.55f, 17f, 9f, 17f); close()
                moveTo(9f, 13f); horizontalLineTo(6f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); horizontalLineToRelative(3f); curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                curveTo(10f, 12.55f, 9.55f, 13f, 9f, 13f); close(); moveTo(9f, 9f)
                horizontalLineTo(6f); curveTo(5.45f, 9f, 5f, 8.55f, 5f, 8f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(3f); curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); curveTo(10f, 8.55f, 9.55f, 9f, 9f, 9f)
                close(); moveTo(18.7f, 11.12f); lineToRelative(-3.17f, 3.17f)
                curveToRelative(-0.39f, 0.39f, -1.03f, 0.39f, -1.42f, 0f); lineToRelative(-1.41f, -1.42f); curveToRelative(-0.39f, -0.39f, -0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f); lineToRelative(0.71f, 0.71f); lineToRelative(2.47f, -2.47f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f); lineToRelative(0.01f, 0.01f); curveTo(19.09f, 10.1f, 19.09f, 10.74f, 18.7f, 11.12f)
                close()
            }
        }
    }

    val HourglassEmpty: ImageVector by lazy {
        roundedIcon("HourglassEmpty") {
            iconPath {
                moveTo(8f, 2f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(3.17f)
                curveToRelative(0f, 0.53f, 0.21f, 1.04f, 0.59f, 1.42f); lineTo(10f, 12f); lineToRelative(-3.42f, 3.42f)
                curveToRelative(-0.37f, 0.38f, -0.58f, 0.89f, -0.58f, 1.42f); lineTo(6f, 20f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(8f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineToRelative(-3.16f)
                curveToRelative(0f, -0.53f, -0.21f, -1.04f, -0.58f, -1.41f); lineTo(14f, 12f); lineToRelative(3.41f, -3.4f)
                curveToRelative(0.38f, -0.38f, 0.59f, -0.89f, 0.59f, -1.42f); lineTo(18f, 4f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                lineTo(8f, 2f); close(); moveTo(16f, 16.5f)
                lineTo(16f, 19f); curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f); lineTo(9f, 20f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); verticalLineToRelative(-2.5f); lineToRelative(4f, -4f)
                lineToRelative(4f, 4f); close(); moveTo(12f, 11.5f)
                lineToRelative(-4f, -4f); lineTo(8f, 5f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(6f); curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); verticalLineToRelative(2.5f)
                lineToRelative(-4f, 4f); close()
            }
        }
    }

    val Inbox: ImageVector by lazy {
        roundedIcon("Inbox") {
            iconPath {
                moveTo(19f, 3f); horizontalLineTo(5f); curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f)
                verticalLineToRelative(14f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(5f); curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f)
                close(); moveTo(19f, 5f); verticalLineToRelative(9f)
                horizontalLineToRelative(-3.56f); curveToRelative(-0.36f, 0f, -0.68f, 0.19f, -0.86f, 0.5f); curveTo(14.06f, 15.4f, 13.11f, 16f, 12f, 16f)
                reflectiveCurveToRelative(-2.06f, -0.6f, -2.58f, -1.5f); curveTo(9.24f, 14.19f, 8.91f, 14f, 8.56f, 14f); horizontalLineTo(5f)
                verticalLineTo(5f); horizontalLineTo(19f); close()
            }
        }
    }

    val Inventory2: ImageVector by lazy {
        roundedIcon("Inventory2") {
            iconPath {
                moveTo(20f, 2f); horizontalLineTo(4f); curveTo(3f, 2f, 2f, 2.9f, 2f, 4f)
                verticalLineToRelative(3.01f); curveTo(2f, 7.73f, 2.43f, 8.35f, 3f, 8.7f); verticalLineTo(20f)
                curveToRelative(0f, 1.1f, 1.1f, 2f, 2f, 2f); horizontalLineToRelative(14f); curveToRelative(0.9f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(8.7f); curveToRelative(0.57f, -0.35f, 1f, -0.97f, 1f, -1.69f); verticalLineTo(4f)
                curveTo(22f, 2.9f, 21f, 2f, 20f, 2f); close(); moveTo(14f, 14f)
                horizontalLineToRelative(-4f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); verticalLineToRelative(0f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); horizontalLineToRelative(4f); curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                verticalLineToRelative(0f); curveTo(15f, 13.55f, 14.55f, 14f, 14f, 14f); close()
                moveTo(20f, 7f); horizontalLineTo(4f); verticalLineTo(4f)
                horizontalLineToRelative(16f); verticalLineTo(7f); close()
            }
        }
    }

    val Language: ImageVector by lazy {
        roundedIcon("Language") {
            iconPath {
                moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.47f, 10f, 9.99f, 10f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
                moveTo(18.92f, 8f); horizontalLineToRelative(-2.95f); curveToRelative(-0.32f, -1.25f, -0.78f, -2.45f, -1.38f, -3.56f)
                curveToRelative(1.84f, 0.63f, 3.37f, 1.91f, 4.33f, 3.56f); close(); moveTo(12f, 4.04f)
                curveToRelative(0.83f, 1.2f, 1.48f, 2.53f, 1.91f, 3.96f); horizontalLineToRelative(-3.82f); curveToRelative(0.43f, -1.43f, 1.08f, -2.76f, 1.91f, -3.96f)
                close(); moveTo(4.26f, 14f); curveTo(4.1f, 13.36f, 4f, 12.69f, 4f, 12f)
                reflectiveCurveToRelative(0.1f, -1.36f, 0.26f, -2f); horizontalLineToRelative(3.38f); curveToRelative(-0.08f, 0.66f, -0.14f, 1.32f, -0.14f, 2f)
                reflectiveCurveToRelative(0.06f, 1.34f, 0.14f, 2f); lineTo(4.26f, 14f); close()
                moveTo(5.08f, 16f); horizontalLineToRelative(2.95f); curveToRelative(0.32f, 1.25f, 0.78f, 2.45f, 1.38f, 3.56f)
                curveToRelative(-1.84f, -0.63f, -3.37f, -1.9f, -4.33f, -3.56f); close(); moveTo(8.03f, 8f)
                lineTo(5.08f, 8f); curveToRelative(0.96f, -1.66f, 2.49f, -2.93f, 4.33f, -3.56f); curveTo(8.81f, 5.55f, 8.35f, 6.75f, 8.03f, 8f)
                close(); moveTo(12f, 19.96f); curveToRelative(-0.83f, -1.2f, -1.48f, -2.53f, -1.91f, -3.96f)
                horizontalLineToRelative(3.82f); curveToRelative(-0.43f, 1.43f, -1.08f, 2.76f, -1.91f, 3.96f); close()
                moveTo(14.34f, 14f); lineTo(9.66f, 14f); curveToRelative(-0.09f, -0.66f, -0.16f, -1.32f, -0.16f, -2f)
                reflectiveCurveToRelative(0.07f, -1.35f, 0.16f, -2f); horizontalLineToRelative(4.68f); curveToRelative(0.09f, 0.65f, 0.16f, 1.32f, 0.16f, 2f)
                reflectiveCurveToRelative(-0.07f, 1.34f, -0.16f, 2f); close(); moveTo(14.59f, 19.56f)
                curveToRelative(0.6f, -1.11f, 1.06f, -2.31f, 1.38f, -3.56f); horizontalLineToRelative(2.95f); curveToRelative(-0.96f, 1.65f, -2.49f, 2.93f, -4.33f, 3.56f)
                close(); moveTo(16.36f, 14f); curveToRelative(0.08f, -0.66f, 0.14f, -1.32f, 0.14f, -2f)
                reflectiveCurveToRelative(-0.06f, -1.34f, -0.14f, -2f); horizontalLineToRelative(3.38f); curveToRelative(0.16f, 0.64f, 0.26f, 1.31f, 0.26f, 2f)
                reflectiveCurveToRelative(-0.1f, 1.36f, -0.26f, 2f); horizontalLineToRelative(-3.38f); close()
            }
        }
    }

    val LocalShipping: ImageVector by lazy {
        roundedIcon("LocalShipping") {
            iconPath {
                moveTo(19.5f, 8f); lineTo(17f, 8f); lineTo(17f, 6f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); lineTo(3f, 4f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(9f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f)
                reflectiveCurveToRelative(3f, -1.34f, 3f, -3f); horizontalLineToRelative(6f); curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f)
                reflectiveCurveToRelative(3f, -1.34f, 3f, -3f); horizontalLineToRelative(1f); curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-3.33f); curveToRelative(0f, -0.43f, -0.14f, -0.85f, -0.4f, -1.2f); lineTo(20.3f, 8.4f)
                curveToRelative(-0.19f, -0.25f, -0.49f, -0.4f, -0.8f, -0.4f); close(); moveTo(6f, 18f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); reflectiveCurveToRelative(0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f); close(); moveTo(19.5f, 9.5f)
                lineToRelative(1.96f, 2.5f); lineTo(17f, 12f); lineTo(17f, 9.5f)
                horizontalLineToRelative(2.5f); close(); moveTo(18f, 18f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); reflectiveCurveToRelative(0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f); close()
            }
        }
    }

    val OpenInNew: ImageVector by lazy {
        roundedIcon("OpenInNew") {
            iconPath {
                moveTo(18f, 19f); horizontalLineTo(6f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineTo(6f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); horizontalLineToRelative(5f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f); reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f); horizontalLineTo(5f)
                curveToRelative(-1.11f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(14f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(14f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineToRelative(-6f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f); verticalLineToRelative(5f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f); close(); moveTo(14f, 4f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f); horizontalLineToRelative(2.59f); lineToRelative(-9.13f, 9.13f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f); curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f); lineTo(19f, 6.41f)
                verticalLineTo(9f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f); reflectiveCurveToRelative(1f, -0.45f, 1f, -1f)
                verticalLineTo(4f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); horizontalLineToRelative(-5f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); close()
            }
        }
    }

    val PauseCircle: ImageVector by lazy {
        roundedIcon("PauseCircle") {
            iconPath {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
                reflectiveCurveToRelative(10f, -4.48f, 10f, -10f); reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
                moveTo(10f, 16f); lineTo(10f, 16f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineTo(9f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); lineToRelative(0f, 0f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); verticalLineToRelative(6f); curveTo(11f, 15.55f, 10.55f, 16f, 10f, 16f)
                close(); moveTo(14f, 16f); lineTo(14f, 16f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); verticalLineTo(9f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                lineToRelative(0f, 0f); curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); verticalLineToRelative(6f)
                curveTo(15f, 15.55f, 14.55f, 16f, 14f, 16f); close()
            }
        }
    }

    val Public: ImageVector by lazy {
        roundedIcon("Public") {
            iconPath {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
                reflectiveCurveToRelative(10f, -4.48f, 10f, -10f); reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
                moveTo(11f, 19.93f); curveToRelative(-3.95f, -0.49f, -7f, -3.85f, -7f, -7.93f); curveToRelative(0f, -0.62f, 0.08f, -1.21f, 0.21f, -1.79f)
                lineTo(9f, 15f); verticalLineToRelative(1f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                verticalLineToRelative(1.93f); close(); moveTo(17.9f, 17.39f)
                curveToRelative(-0.26f, -0.81f, -1f, -1.39f, -1.9f, -1.39f); horizontalLineToRelative(-1f); verticalLineToRelative(-3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); lineTo(8f, 12f); verticalLineToRelative(-2f)
                horizontalLineToRelative(2f); curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f); lineTo(11f, 7f)
                horizontalLineToRelative(2f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineToRelative(-0.41f)
                curveToRelative(2.93f, 1.19f, 5f, 4.06f, 5f, 7.41f); curveToRelative(0f, 2.08f, -0.8f, 3.97f, -2.1f, 5.39f); close()
            }
        }
    }

    val Schedule: ImageVector by lazy {
        roundedIcon("Schedule") {
            iconPath {
                moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.47f, 10f, 9.99f, 10f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
                moveTo(12f, 20f); curveToRelative(-4.42f, 0f, -8f, -3.58f, -8f, -8f); reflectiveCurveToRelative(3.58f, -8f, 8f, -8f)
                reflectiveCurveToRelative(8f, 3.58f, 8f, 8f); reflectiveCurveToRelative(-3.58f, 8f, -8f, 8f); close()
                moveTo(11.78f, 7f); horizontalLineToRelative(-0.06f); curveToRelative(-0.4f, 0f, -0.72f, 0.32f, -0.72f, 0.72f)
                verticalLineToRelative(4.72f); curveToRelative(0f, 0.35f, 0.18f, 0.68f, 0.49f, 0.86f); lineToRelative(4.15f, 2.49f)
                curveToRelative(0.34f, 0.2f, 0.78f, 0.1f, 0.98f, -0.24f); curveToRelative(0.21f, -0.34f, 0.1f, -0.79f, -0.25f, -0.99f); lineToRelative(-3.87f, -2.3f)
                lineTo(12.5f, 7.72f); curveToRelative(0f, -0.4f, -0.32f, -0.72f, -0.72f, -0.72f); close()
            }
        }
    }

    val SearchOff: ImageVector by lazy {
        roundedIcon("SearchOff") {
            iconPath {
                moveTo(15.5f, 14f); horizontalLineToRelative(-0.79f); lineToRelative(-0.28f, -0.27f)
                curveToRelative(1.2f, -1.4f, 1.82f, -3.31f, 1.48f, -5.34f); curveToRelative(-0.47f, -2.78f, -2.79f, -4.99f, -5.58f, -5.34f); curveTo(6.54f, 2.58f, 3.3f, 5.38f, 3.03f, 9f)
                horizontalLineToRelative(2.02f); curveToRelative(0.24f, -2.12f, 1.92f, -3.8f, 4.06f, -3.98f); curveTo(11.65f, 4.8f, 14f, 6.95f, 14f, 9.5f)
                curveToRelative(0f, 2.49f, -2.01f, 4.5f, -4.5f, 4.5f); curveToRelative(-0.17f, 0f, -0.33f, -0.03f, -0.5f, -0.05f); lineToRelative(0f, 2.02f)
                curveToRelative(0f, 0f, 0f, 0f, 0.01f, 0.01f); curveToRelative(1.8f, 0.13f, 3.47f, -0.47f, 4.72f, -1.55f); lineTo(14f, 14.71f)
                verticalLineToRelative(0.79f); lineToRelative(4.25f, 4.25f); curveToRelative(0.41f, 0.41f, 1.08f, 0.41f, 1.49f, 0f)
                lineToRelative(0f, 0f); curveToRelative(0.41f, -0.41f, 0.41f, -1.08f, 0f, -1.49f); lineTo(15.5f, 14f)
                close()
            }
            iconPath {
                moveTo(6.12f, 11.17f); lineTo(4f, 13.29f); lineToRelative(-2.12f, -2.12f)
                curveToRelative(-0.2f, -0.2f, -0.51f, -0.2f, -0.71f, 0f); lineToRelative(0f, 0f); curveToRelative(-0.2f, 0.2f, -0.2f, 0.51f, 0f, 0.71f)
                lineTo(3.29f, 14f); lineToRelative(-2.12f, 2.12f); curveToRelative(-0.2f, 0.2f, -0.2f, 0.51f, 0f, 0.71f)
                lineToRelative(0f, 0f); curveToRelative(0.2f, 0.2f, 0.51f, 0.2f, 0.71f, 0f); lineTo(4f, 14.71f)
                lineToRelative(2.12f, 2.12f); curveToRelative(0.2f, 0.2f, 0.51f, 0.2f, 0.71f, 0f); lineToRelative(0f, 0f)
                curveToRelative(0.2f, -0.2f, 0.2f, -0.51f, 0f, -0.71f); lineTo(4.71f, 14f); lineToRelative(2.12f, -2.12f)
                curveToRelative(0.2f, -0.2f, 0.2f, -0.51f, 0f, -0.71f); lineToRelative(0f, 0f); curveTo(6.63f, 10.98f, 6.32f, 10.98f, 6.12f, 11.17f)
                close()
            }
        }
    }

    val TravelExplore: ImageVector by lazy {
        roundedIcon("TravelExplore") {
            iconPath {
                moveTo(19.3f, 16.9f); curveToRelative(0.58f, -1.01f, 0.95f, -2.23f, 0.51f, -3.65f); curveToRelative(-0.53f, -1.72f, -2.04f, -3.05f, -3.84f, -3.22f)
                curveToRelative(-2.87f, -0.28f, -5.23f, 2.07f, -4.95f, 4.95f); curveToRelative(0.18f, 1.79f, 1.5f, 3.31f, 3.22f, 3.84f); curveToRelative(1.43f, 0.44f, 2.64f, 0.07f, 3.65f, -0.51f)
                lineToRelative(2.5f, 2.5f); curveToRelative(0.39f, 0.39f, 1.01f, 0.39f, 1.4f, 0f); lineToRelative(0f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.01f, 0f, -1.4f); lineTo(19.3f, 16.9f); close()
                moveTo(15.5f, 17f); curveToRelative(-1.4f, 0f, -2.5f, -1.1f, -2.5f, -2.5f); reflectiveCurveToRelative(1.1f, -2.5f, 2.5f, -2.5f)
                reflectiveCurveToRelative(2.5f, 1.1f, 2.5f, 2.5f); reflectiveCurveTo(16.9f, 17f, 15.5f, 17f); close()
                moveTo(12f, 20f); verticalLineToRelative(2f); curveTo(6.48f, 22f, 2f, 17.52f, 2f, 12f)
                curveTo(2f, 6.48f, 6.48f, 2f, 12f, 2f); curveToRelative(4.84f, 0f, 8.87f, 3.44f, 9.8f, 8f); horizontalLineToRelative(-2.07f)
                curveToRelative(-0.64f, -2.46f, -2.4f, -4.47f, -4.73f, -5.41f); verticalLineTo(5f); curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f)
                horizontalLineToRelative(-2f); verticalLineToRelative(2f); curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
                horizontalLineTo(8f); verticalLineToRelative(2f); horizontalLineToRelative(2f)
                verticalLineToRelative(3f); horizontalLineTo(9f); lineToRelative(-4.79f, -4.79f)
                curveTo(4.08f, 10.79f, 4f, 11.38f, 4f, 12f); curveTo(4f, 16.41f, 7.59f, 20f, 12f, 20f); close()
            }
        }
    }

    val Tune: ImageVector by lazy {
        roundedIcon("Tune") {
            iconPath {
                moveTo(3f, 18f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f); horizontalLineToRelative(5f)
                verticalLineToRelative(-2f); lineTo(4f, 17f); curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                close(); moveTo(3f, 6f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(9f); lineTo(13f, 5f); lineTo(4f, 5f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); close(); moveTo(13f, 20f)
                verticalLineToRelative(-1f); horizontalLineToRelative(7f); curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f); horizontalLineToRelative(-7f); verticalLineToRelative(-1f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f); verticalLineToRelative(4f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f); reflectiveCurveToRelative(1f, -0.45f, 1f, -1f); close()
                moveTo(7f, 10f); verticalLineToRelative(1f); lineTo(4f, 11f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); reflectiveCurveToRelative(0.45f, 1f, 1f, 1f); horizontalLineToRelative(3f)
                verticalLineToRelative(1f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f); reflectiveCurveToRelative(1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-4f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                close(); moveTo(21f, 12f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                horizontalLineToRelative(-9f); verticalLineToRelative(2f); horizontalLineToRelative(9f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f); close(); moveTo(16f, 9f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f); lineTo(17f, 7f); horizontalLineToRelative(3f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f); reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f); horizontalLineToRelative(-3f)
                lineTo(17f, 4f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(4f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f); close()
            }
        }
    }

    val Visibility: ImageVector by lazy {
        roundedIcon("Visibility") {
            iconPath {
                moveTo(12f, 4f); curveTo(7f, 4f, 2.73f, 7.11f, 1f, 11.5f); curveTo(2.73f, 15.89f, 7f, 19f, 12f, 19f)
                reflectiveCurveToRelative(9.27f, -3.11f, 11f, -7.5f); curveTo(21.27f, 7.11f, 17f, 4f, 12f, 4f); close()
                moveTo(12f, 16.5f); curveToRelative(-2.76f, 0f, -5f, -2.24f, -5f, -5f); reflectiveCurveToRelative(2.24f, -5f, 5f, -5f)
                reflectiveCurveToRelative(5f, 2.24f, 5f, 5f); reflectiveCurveToRelative(-2.24f, 5f, -5f, 5f); close()
                moveTo(12f, 8.5f); curveToRelative(-1.66f, 0f, -3f, 1.34f, -3f, 3f); reflectiveCurveToRelative(1.34f, 3f, 3f, 3f)
                reflectiveCurveToRelative(3f, -1.34f, 3f, -3f); reflectiveCurveToRelative(-1.34f, -3f, -3f, -3f); close()
            }
        }
    }

    val VisibilityOff: ImageVector by lazy {
        roundedIcon("VisibilityOff") {
            iconPath {
                moveTo(12f, 6.5f); curveToRelative(2.76f, 0f, 5f, 2.24f, 5f, 5f); curveToRelative(0f, 0.51f, -0.1f, 1f, -0.24f, 1.46f)
                lineToRelative(3.06f, 3.06f); curveToRelative(1.39f, -1.23f, 2.49f, -2.77f, 3.18f, -4.53f); curveTo(21.27f, 7.11f, 17f, 4f, 12f, 4f)
                curveToRelative(-1.27f, 0f, -2.49f, 0.2f, -3.64f, 0.57f); lineToRelative(2.17f, 2.17f); curveToRelative(0.47f, -0.14f, 0.96f, -0.24f, 1.47f, -0.24f)
                close(); moveTo(2.71f, 3.16f); curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(1.97f, 1.97f); curveTo(3.06f, 7.83f, 1.77f, 9.53f, 1f, 11.5f); curveTo(2.73f, 15.89f, 7f, 19f, 12f, 19f)
                curveToRelative(1.52f, 0f, 2.97f, -0.3f, 4.31f, -0.82f); lineToRelative(2.72f, 2.72f); curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f); lineTo(4.13f, 3.16f); curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.42f, 0f)
                close(); moveTo(12f, 16.5f); curveToRelative(-2.76f, 0f, -5f, -2.24f, -5f, -5f)
                curveToRelative(0f, -0.77f, 0.18f, -1.5f, 0.49f, -2.14f); lineToRelative(1.57f, 1.57f); curveToRelative(-0.03f, 0.18f, -0.06f, 0.37f, -0.06f, 0.57f)
                curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f); curveToRelative(0.2f, 0f, 0.38f, -0.03f, 0.57f, -0.07f); lineTo(14.14f, 16f)
                curveToRelative(-0.65f, 0.32f, -1.37f, 0.5f, -2.14f, 0.5f); close(); moveTo(14.97f, 11.17f)
                curveToRelative(-0.15f, -1.4f, -1.25f, -2.49f, -2.64f, -2.64f); lineToRelative(2.64f, 2.64f); close()
            }
        }
    }

    val WarningAmber: ImageVector by lazy {
        roundedIcon("WarningAmber") {
            iconPath {
                moveTo(12f, 5.99f); lineTo(19.53f, 19f); lineTo(4.47f, 19f)
                lineTo(12f, 5.99f); moveTo(2.74f, 18f); curveToRelative(-0.77f, 1.33f, 0.19f, 3f, 1.73f, 3f)
                horizontalLineToRelative(15.06f); curveToRelative(1.54f, 0f, 2.5f, -1.67f, 1.73f, -3f); lineTo(13.73f, 4.99f)
                curveToRelative(-0.77f, -1.33f, -2.69f, -1.33f, -3.46f, 0f); lineTo(2.74f, 18f); close()
                moveTo(11f, 11f); verticalLineToRelative(2f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                reflectiveCurveToRelative(1f, -0.45f, 1f, -1f); verticalLineToRelative(-2f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f); close(); moveTo(11f, 16f)
                horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f)
                close()
            }
        }
    }


    val Description: ImageVector by lazy {
        roundedIcon("Description") {
            iconPath {
                moveTo(14.59f, 2.59f); curveToRelative(-0.38f, -0.38f, -0.89f, -0.59f, -1.42f, -0.59f); lineTo(6f, 2f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(16f); curveToRelative(0f, 1.1f, 0.89f, 2f, 1.99f, 2f)
                lineTo(18f, 22f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); lineTo(20f, 8.83f)
                curveToRelative(0f, -0.53f, -0.21f, -1.04f, -0.59f, -1.41f); lineToRelative(-4.82f, -4.83f); close()
                moveTo(15f, 18f); lineTo(9f, 18f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                reflectiveCurveToRelative(0.45f, -1f, 1f, -1f); horizontalLineToRelative(6f); curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f); close(); moveTo(15f, 14f)
                lineTo(9f, 14f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); reflectiveCurveToRelative(0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(6f); curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                close(); moveTo(13f, 8f); lineTo(13f, 3.5f)
                lineTo(18.5f, 9f); lineTo(14f, 9f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                close()
            }
        }
    }

    val ReceiptLong: ImageVector by lazy {
        roundedIcon("ReceiptLong") {
            iconPath {
                moveTo(14f, 9f); horizontalLineToRelative(-4f); curveTo(9.45f, 9f, 9f, 8.55f, 9f, 8f)
                verticalLineToRelative(0f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); horizontalLineToRelative(4f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); verticalLineToRelative(0f); curveTo(15f, 8.55f, 14.55f, 9f, 14f, 9f)
                close()
            }
            iconPath {
                moveTo(14f, 12f); horizontalLineToRelative(-4f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineToRelative(0f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); horizontalLineToRelative(4f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); verticalLineToRelative(0f); curveTo(15f, 11.55f, 14.55f, 12f, 14f, 12f)
                close()
            }
            iconPath {
                moveTo(19.5f, 3.5f); lineTo(18f, 2f); lineToRelative(-1.5f, 1.5f)
                lineTo(15f, 2f); lineToRelative(-1.5f, 1.5f); lineTo(12f, 2f)
                lineToRelative(-1.5f, 1.5f); lineTo(9f, 2f); lineTo(7.5f, 3.5f)
                lineTo(6f, 2f); verticalLineToRelative(14f); horizontalLineTo(4f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); verticalLineToRelative(2f); curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f)
                horizontalLineToRelative(12f); curveToRelative(1.66f, 0f, 3f, -1.34f, 3f, -3f); verticalLineTo(2f)
                lineTo(19.5f, 3.5f); close(); moveTo(15f, 20f)
                horizontalLineTo(6f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); verticalLineToRelative(-1f)
                horizontalLineToRelative(3f); horizontalLineToRelative(4f); horizontalLineToRelative(3f)
                verticalLineTo(20f); close(); moveTo(19f, 19f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f); reflectiveCurveToRelative(-1f, -0.45f, -1f, -1f); verticalLineToRelative(-2f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); horizontalLineToRelative(-2f); horizontalLineToRelative(-2f)
                horizontalLineTo(8f); verticalLineTo(5f); horizontalLineToRelative(11f)
                verticalLineTo(19f); close()
            }
            iconPath {
                moveTo(17f, 8f); moveToRelative(-1f, 0f); arcToRelative(1f, 1f, 0f, true, true, 2f, 0f)
                arcToRelative(1f, 1f, 0f, true, true, -2f, 0f)
            }
            iconPath {
                moveTo(17f, 11f); moveToRelative(-1f, 0f); arcToRelative(1f, 1f, 0f, true, true, 2f, 0f)
                arcToRelative(1f, 1f, 0f, true, true, -2f, 0f)
            }
        }
    }

    val PhotoLibrary: ImageVector by lazy {
        roundedIcon("PhotoLibrary") {
            iconPath {
                moveTo(22f, 16f); lineTo(22f, 4f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                lineTo(8f, 2f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(12f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(12f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                close(); moveTo(11.4f, 12.53f); lineToRelative(1.63f, 2.18f)
                lineToRelative(2.58f, -3.22f); curveToRelative(0.2f, -0.25f, 0.58f, -0.25f, 0.78f, 0f); lineToRelative(2.96f, 3.7f)
                curveToRelative(0.26f, 0.33f, 0.03f, 0.81f, -0.39f, 0.81f); lineTo(9f, 16f); curveToRelative(-0.41f, 0f, -0.65f, -0.47f, -0.4f, -0.8f)
                lineToRelative(2f, -2.67f); curveToRelative(0.2f, -0.26f, 0.6f, -0.26f, 0.8f, 0f); close()
                moveTo(2f, 7f); verticalLineToRelative(13f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(13f); curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f); reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f)
                lineTo(5f, 20f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); lineTo(4f, 7f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f); close()
            }
        }
    }

    val ChatBubbleOutline: ImageVector by lazy {
        roundedIcon("ChatBubbleOutline") {
            iconPath {
                moveTo(20f, 4f); verticalLineToRelative(12f); horizontalLineTo(5.17f)
                lineTo(4f, 17.17f); verticalLineTo(4f); horizontalLineTo(20f)
                moveTo(20f, 2f); horizontalLineTo(4f); curveTo(2.9f, 2f, 2f, 2.9f, 2f, 4f)
                verticalLineToRelative(15.59f); curveToRelative(0f, 0.89f, 1.08f, 1.34f, 1.71f, 0.71f); lineTo(6f, 18f)
                horizontalLineToRelative(14f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(4f)
                curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f); lineTo(20f, 2f); close()
            }
        }
    }

    val AttachFile: ImageVector by lazy {
        roundedIcon("AttachFile") {
            iconPath {
                moveTo(16.5f, 6.75f); verticalLineToRelative(10.58f); curveToRelative(0f, 2.09f, -1.53f, 3.95f, -3.61f, 4.15f)
                curveToRelative(-2.39f, 0.23f, -4.39f, -1.64f, -4.39f, -3.98f); verticalLineTo(5.14f); curveToRelative(0f, -1.31f, 0.94f, -2.5f, 2.24f, -2.63f)
                curveToRelative(1.5f, -0.15f, 2.76f, 1.02f, 2.76f, 2.49f); verticalLineToRelative(10.5f); curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
                reflectiveCurveToRelative(-1f, -0.45f, -1f, -1f); verticalLineTo(6.75f); curveToRelative(0f, -0.41f, -0.34f, -0.75f, -0.75f, -0.75f)
                reflectiveCurveToRelative(-0.75f, 0.34f, -0.75f, 0.75f); verticalLineToRelative(8.61f); curveToRelative(0f, 1.31f, 0.94f, 2.5f, 2.24f, 2.63f)
                curveToRelative(1.5f, 0.15f, 2.76f, -1.02f, 2.76f, -2.49f); verticalLineTo(5.17f); curveToRelative(0f, -2.09f, -1.53f, -3.95f, -3.61f, -4.15f)
                curveTo(9.01f, 0.79f, 7f, 2.66f, 7f, 5f); verticalLineToRelative(12.27f); curveToRelative(0f, 2.87f, 2.1f, 5.44f, 4.96f, 5.71f)
                curveToRelative(3.29f, 0.3f, 6.04f, -2.26f, 6.04f, -5.48f); verticalLineTo(6.75f); curveToRelative(0f, -0.41f, -0.34f, -0.75f, -0.75f, -0.75f)
                reflectiveCurveToRelative(-0.75f, 0.34f, -0.75f, 0.75f); close()
            }
        }
    }

    val BarChart: ImageVector by lazy {
        roundedIcon("BarChart") {
            iconPath {
                moveTo(6f, 20f); curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f); verticalLineToRelative(-7f)
                curveToRelative(0f, -1.1f, 0.9f, -2f, 2f, -2f); reflectiveCurveToRelative(2f, 0.9f, 2f, 2f)
                verticalLineToRelative(7f); curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f); close()
                moveTo(12f, 20f); curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f); verticalLineTo(6f)
                curveToRelative(0f, -1.1f, 0.9f, -2f, 2f, -2f); reflectiveCurveToRelative(2f, 0.9f, 2f, 2f)
                verticalLineToRelative(12f); curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f); close()
                moveTo(18f, 20f); curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f); verticalLineToRelative(-4f)
                curveToRelative(0f, -1.1f, 0.9f, -2f, 2f, -2f); reflectiveCurveToRelative(2f, 0.9f, 2f, 2f)
                verticalLineToRelative(4f); curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f); close()
            }
        }
    }

    /**
     * Clean, friendly AI little robot icon tailored for the center Liquid Glass tab bar slot.
     */
    val AiRobot: ImageVector by lazy {
        roundedIcon("AiRobot") {
            // Antenna stem & tip
            iconPath {
                moveTo(12f, 2.2f)
                curveToRelative(-0.95f, 0f, -1.7f, 0.75f, -1.7f, 1.7f)
                curveToRelative(0f, 0.65f, 0.36f, 1.21f, 0.9f, 1.49f)
                verticalLineTo(7f)
                horizontalLineToRelative(1.6f)
                verticalLineTo(5.39f)
                curveToRelative(0.54f, -0.28f, 0.9f, -0.84f, 0.9f, -1.49f)
                curveToRelative(0f, -0.95f, -0.75f, -1.7f, -1.7f, -1.7f)
                close()
            }
            // Side ear nodes
            iconPath {
                moveTo(3.2f, 11.4f)
                horizontalLineTo(4.2f)
                verticalLineToRelative(5.2f)
                horizontalLineTo(3.2f)
                curveToRelative(-0.85f, 0f, -1.5f, -0.65f, -1.5f, -1.5f)
                verticalLineToRelative(-2.2f)
                curveToRelative(0f, -0.85f, 0.65f, -1.5f, 1.5f, -1.5f)
                close()
                moveTo(20.8f, 11.4f)
                curveToRelative(0.85f, 0f, 1.5f, 0.65f, 1.5f, 1.5f)
                verticalLineToRelative(2.2f)
                curveToRelative(0f, 0.85f, -0.65f, 1.5f, -1.5f, 1.5f)
                horizontalLineToRelative(-1f)
                verticalLineToRelative(-5.2f)
                horizontalLineToRelative(1f)
                close()
            }
            // Rounded robot head with punched-out visor window (even-odd)
            iconPath(fillType = PathFillType.EvenOdd) {
                moveTo(8.2f, 7f)
                horizontalLineToRelative(7.6f)
                curveToRelative(2.4f, 0f, 4.2f, 1.8f, 4.2f, 4.2f)
                verticalLineToRelative(5.4f)
                curveToRelative(0f, 2.4f, -1.8f, 4.2f, -4.2f, 4.2f)
                horizontalLineTo(8.2f)
                curveTo(5.8f, 20.8f, 4f, 19f, 4f, 16.6f)
                verticalLineToRelative(-5.4f)
                curveTo(4f, 8.8f, 5.8f, 7f, 8.2f, 7f)
                close()
                moveTo(8.5f, 10.6f)
                curveToRelative(-1.2f, 0f, -2.1f, 0.9f, -2.1f, 2.1f)
                verticalLineToRelative(2.4f)
                curveToRelative(0f, 1.2f, 0.9f, 2.1f, 2.1f, 2.1f)
                horizontalLineToRelative(7f)
                curveToRelative(1.2f, 0f, 2.1f, -0.9f, 2.1f, -2.1f)
                verticalLineToRelative(-2.4f)
                curveToRelative(0f, -1.2f, -0.9f, -2.1f, -2.1f, -2.1f)
                horizontalLineTo(8.5f)
                close()
            }
            // Left & right bright eyes
            iconPath {
                moveTo(9.8f, 13.9f)
                moveToRelative(-1.25f, 0f)
                arcToRelative(1.25f, 1.25f, 0f, true, true, 2.5f, 0f)
                arcToRelative(1.25f, 1.25f, 0f, true, true, -2.5f, 0f)
                moveTo(14.2f, 13.9f)
                moveToRelative(-1.25f, 0f)
                arcToRelative(1.25f, 1.25f, 0f, true, true, 2.5f, 0f)
                arcToRelative(1.25f, 1.25f, 0f, true, true, -2.5f, 0f)
            }
        }
    }
}
