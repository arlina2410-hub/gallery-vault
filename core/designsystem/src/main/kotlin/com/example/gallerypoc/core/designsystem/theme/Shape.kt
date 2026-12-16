package com.example.gallerypoc.core.designsystem.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Shape tokens from PHASE1_UI §2: square tiles, 12 dp album covers, 28 dp sheets, round bars. */
@Immutable
data class GalleryShapes(
    val tile: Shape = RectangleShape,
    val albumCover: CornerBasedShape = RoundedCornerShape(12.dp),
    val sheet: CornerBasedShape = RoundedCornerShape(28.dp),
    val floatingBar: Shape = RoundedCornerShape(percent = 50),
)

val GalleryShapesDefaults: GalleryShapes = GalleryShapes()

internal fun GalleryShapes.toMaterialShapes(): Shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = albumCover,
    large = sheet,
    extraLarge = sheet,
)
