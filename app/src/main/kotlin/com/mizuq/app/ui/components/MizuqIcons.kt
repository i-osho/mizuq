package com.mizuq.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Minimal monochrome 24dp vector icons (avoids pulling in `material-icons-extended`). */
object MizuqIcons {
    val Home: ImageVector by lazy {
        strokeIcon("Home") {
            moveTo(3f, 10.5f)
            lineTo(12f, 3f)
            lineTo(21f, 10.5f)
            moveTo(5.5f, 9.5f)
            lineTo(5.5f, 20f)
            lineTo(18.5f, 20f)
            lineTo(18.5f, 9.5f)
        }
    }

    val Accounts: ImageVector by lazy {
        strokeIcon("Accounts") {
            moveTo(3f, 7f)
            lineTo(21f, 7f)
            lineTo(21f, 19f)
            lineTo(3f, 19f)
            close()
            moveTo(3f, 11f)
            lineTo(21f, 11f)
            moveTo(15f, 15f)
            lineTo(18f, 15f)
        }
    }

    val Transactions: ImageVector by lazy {
        strokeIcon("Transactions") {
            moveTo(5f, 7f)
            lineTo(19f, 7f)
            moveTo(5f, 12f)
            lineTo(19f, 12f)
            moveTo(5f, 17f)
            lineTo(14f, 17f)
        }
    }

    val Stats: ImageVector by lazy {
        strokeIcon("Stats") {
            moveTo(5f, 19f)
            lineTo(5f, 13f)
            moveTo(12f, 19f)
            lineTo(12f, 6f)
            moveTo(19f, 19f)
            lineTo(19f, 10f)
        }
    }

    val Inbox: ImageVector by lazy {
        strokeIcon("Inbox") {
            moveTo(4f, 13f)
            lineTo(6.5f, 5f)
            lineTo(17.5f, 5f)
            lineTo(20f, 13f)
            lineTo(20f, 19f)
            lineTo(4f, 19f)
            close()
            moveTo(4f, 13f)
            lineTo(9f, 13f)
            lineTo(10.5f, 15.5f)
            lineTo(13.5f, 15.5f)
            lineTo(15f, 13f)
            lineTo(20f, 13f)
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            moveTo(4f, 8f)
            lineTo(20f, 8f)
            moveTo(4f, 16f)
            lineTo(20f, 16f)
            moveTo(9f, 5.5f)
            lineTo(9f, 10.5f)
            moveTo(15f, 13.5f)
            lineTo(15f, 18.5f)
        }
    }

    val Add: ImageVector by lazy {
        strokeIcon("Add") {
            moveTo(12f, 5f)
            lineTo(12f, 19f)
            moveTo(5f, 12f)
            lineTo(19f, 12f)
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            moveTo(11f, 5f)
            arcTo(6f, 6f, 0f, isMoreThanHalf = true, isPositiveArc = false, 11f, 17f)
            arcTo(6f, 6f, 0f, isMoreThanHalf = true, isPositiveArc = false, 11f, 5f)
            moveTo(15.5f, 15.5f)
            lineTo(20f, 20f)
        }
    }

    val Filter: ImageVector by lazy {
        strokeIcon("Filter") {
            moveTo(4f, 6f)
            lineTo(20f, 6f)
            lineTo(14f, 12.5f)
            lineTo(14f, 18f)
            lineTo(10f, 19.5f)
            lineTo(10f, 12.5f)
            close()
        }
    }

    val Transfer: ImageVector by lazy {
        strokeIcon("Transfer") {
            moveTo(4f, 9f)
            lineTo(18f, 9f)
            moveTo(14.5f, 5.5f)
            lineTo(18.5f, 9f)
            lineTo(14.5f, 12.5f)
            moveTo(20f, 15f)
            lineTo(6f, 15f)
            moveTo(9.5f, 11.5f)
            lineTo(5.5f, 15f)
            lineTo(9.5f, 18.5f)
        }
    }

    val ArrowBack: ImageVector by lazy {
        strokeIcon("ArrowBack") {
            moveTo(19f, 12f)
            lineTo(5f, 12f)
            moveTo(10.5f, 6.5f)
            lineTo(5f, 12f)
            lineTo(10.5f, 17.5f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            moveTo(9.5f, 6f)
            lineTo(15.5f, 12f)
            lineTo(9.5f, 18f)
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            moveTo(6f, 6f)
            lineTo(18f, 18f)
            moveTo(18f, 6f)
            lineTo(6f, 18f)
        }
    }

    val Delete: ImageVector by lazy {
        strokeIcon("Delete") {
            moveTo(5f, 7f)
            lineTo(19f, 7f)
            moveTo(9f, 7f)
            lineTo(9f, 4.5f)
            lineTo(15f, 4.5f)
            lineTo(15f, 7f)
            moveTo(7f, 7f)
            lineTo(8f, 19.5f)
            lineTo(16f, 19.5f)
            lineTo(17f, 7f)
        }
    }

    val Repeat: ImageVector by lazy {
        strokeIcon("Repeat") {
            moveTo(4f, 10f)
            lineTo(18f, 10f)
            moveTo(15f, 7f)
            lineTo(18.5f, 10f)
            lineTo(15f, 13f)
            moveTo(20f, 14f)
            lineTo(6f, 14f)
            moveTo(9f, 11f)
            lineTo(5.5f, 14f)
            lineTo(9f, 17f)
        }
    }

    val Edit: ImageVector by lazy {
        strokeIcon("Edit") {
            moveTo(5f, 19f)
            lineTo(6.2f, 14.5f)
            lineTo(16.2f, 4.5f)
            lineTo(19.5f, 7.8f)
            lineTo(9.5f, 17.8f)
            close()
        }
    }

    val Info: ImageVector by lazy {
        strokeIcon("Info") {
            moveTo(12f, 3.5f)
            arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 20.5f)
            arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 3.5f)
            moveTo(12f, 11f)
            lineTo(12f, 16.5f)
            moveTo(12f, 7.8f)
            lineTo(12f, 8f)
        }
    }

    private fun strokeIcon(
        name: String,
        commands: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector =
        ImageVector
            .Builder(
                name = name,
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = commands,
            ).build()
}
