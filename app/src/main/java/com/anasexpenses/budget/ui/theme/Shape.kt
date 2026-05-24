package com.anasexpenses.budget.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// =============================================================================
// Shape scale — single rounded-rect family, no chamfered corners.
// 16-dp is the bento-card signature radius; inputs use 10 to read as "writable".
// =============================================================================

val ShapeXs = RoundedCornerShape(6.dp)   // chips, small buttons
val ShapeSm = RoundedCornerShape(10.dp)  // input fields
val ShapeMd = RoundedCornerShape(16.dp)  // cards, bottom sheets — bento radius
val ShapeLg = RoundedCornerShape(24.dp)  // FAB, dialog containers
val ShapeXl = RoundedCornerShape(28.dp)  // full-screen sheets

val BudgetShapes: Shapes = Shapes(
    extraSmall = ShapeXs,
    small      = ShapeSm,
    medium     = ShapeMd,
    large      = ShapeLg,
    extraLarge = ShapeXl,
)
