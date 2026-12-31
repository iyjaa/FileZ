package com.iydev.filez

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

// Own folder icon: material-icons-core does not include one
val FolderIcon: ImageVector by lazy {
    ImageVector.Builder("Folder", 24.dp, 24.dp, 24f, 24f)
        .apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 5f)
                lineTo(10f, 5f)
                lineTo(12f, 7f)
                lineTo(21f, 7f)
                lineTo(21f, 19f)
                lineTo(3f, 19f)
                close()
            }
        }
        .build()
}
