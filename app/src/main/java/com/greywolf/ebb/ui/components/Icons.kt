package com.greywolf.ebb.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons drawn from the mockup's SVG paths (24×24 grid). Tint them with Icon(tint=...). */
object EbbIcons {
    private fun icon(name: String, width: Float, vararg paths: String, filled: List<String> = emptyList()): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach {
            b.addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
        filled.forEach { b.addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
        return b.build()
    }

    private const val CIRCLE8 = "M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0"

    val Today = icon("today", 2.2f, CIRCLE8, "M12 8v4l3 2")
    val Trends = icon("trends", 2.2f, "M4 19V11M10 19V5M16 19v-6M22 19H2")
    val Insights = icon("insights", 2f, "M12 3a6 6 0 0 0-3.5 10.9V17h7v-3.1A6 6 0 0 0 12 3zM9.5 20h5")
    val Limits = icon("limits", 2f, "M12 3l7 3v5c0 5-3 8-7 10-4-2-7-5-7-10V6z")
    val Back = icon("back", 2f, "M19 12H5M11 6l-6 6 6 6")
    val Close = icon("close", 2.2f, "M6 6l12 12M18 6L6 18")
    val Chevron = icon("chev", 2f, "M9 6l6 6-6 6")
    val Plus = icon("plus", 2.2f, "M12 5v14M5 12h14")
    val Check = icon("check", 2.4f, "M5 12.5l4.5 4.5L19 7.5")
    val Target = icon("target", 2f, CIRCLE8, "M8.5 12a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0")
    val Moon = icon("moon", 2f, "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z")
    val Gear = icon("gear", 2f, "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0",
        "M12 2.5v2.5M12 19v2.5M2.5 12H5M19 12h2.5M5.3 5.3l1.8 1.8M16.9 16.9l1.8 1.8M5.3 18.7l1.8-1.8M16.9 7.1l1.8-1.8")
    val Breather = icon("breather", 2f, CIRCLE8, filled = listOf("M12 6.5v5.5h5.5a5.5 5.5 0 0 0-5.5-5.5z"))
    val Pause = icon("pause", 0f, filled = listOf("M6 5.5a1.5 1.5 0 0 1 1.5-1.5h1A1.5 1.5 0 0 1 10 5.5v13a1.5 1.5 0 0 1-1.5 1.5h-1A1.5 1.5 0 0 1 6 18.5z",
        "M14 5.5a1.5 1.5 0 0 1 1.5-1.5h1a1.5 1.5 0 0 1 1.5 1.5v13a1.5 1.5 0 0 1-1.5 1.5h-1a1.5 1.5 0 0 1-1.5-1.5z"))
    val Square = icon("square", 0f, filled = listOf("M6 7a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1z"))
    val Lock = icon("lock", 2.2f, "M8 10V7a4 4 0 0 1 8 0v3", filled = listOf("M5 13a3 3 0 0 1 3-3h8a3 3 0 0 1 3 3v4a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3z"))
    val ArrowUp = icon("up", 2.2f, "M12 19V5M6 11l6-6 6 6")
    val ArrowDown = icon("down", 2.2f, "M12 5v14M6 13l6 6 6-6")
    val Sparkle = icon("sparkle", 0f, filled = listOf("M12 3l1.9 6.1L20 11l-6.1 1.9L12 19l-1.9-6.1L4 11l6.1-1.9z"))
    val Play = icon("play", 0f, filled = listOf("M8 5.5v13a1 1 0 0 0 1.5.86l10.5-6.5a1 1 0 0 0 0-1.72L9.5 4.64A1 1 0 0 0 8 5.5z"))
    val Bell = icon("bell", 2f, "M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15zM10 21h4")
    val Phone = icon("phone", 2f, "M7 3h10a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zM10.5 18h3")
    val Layers = icon("layers", 2f, "M12 3l9 5-9 5-9-5zM3 13l9 5 9-5")
    val Hand = icon("hand", 2f, "M7 11V6a1.5 1.5 0 0 1 3 0v4M10 10V4.5a1.5 1.5 0 0 1 3 0V10M13 10V5.5a1.5 1.5 0 0 1 3 0V11M16 11V8a1.5 1.5 0 0 1 3 0v6a7 7 0 0 1-7 7h-1a6 6 0 0 1-5-2.7L4 14.5a1.5 1.5 0 0 1 2.5-1.6L7 14")
    val Edit = icon("edit", 2f, "M4 20h4L19 9l-4-4L4 16zM13.5 6.5l4 4")
    val More = icon("more", 0f, filled = listOf("M10.5 5a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z", "M10.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z", "M10.5 19a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z"))
    /** 1.1: Uplink (updates): an arrow coming down into the tray. */
    val Uplink = icon("uplink", 2f, "M12 3v9M8 8.5l4 4 4-4", "M4 15.5l8 4.5 8-4.5M4 15.5V13M20 15.5V13")
    val Trash = icon("trash", 2f, "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13")
}
