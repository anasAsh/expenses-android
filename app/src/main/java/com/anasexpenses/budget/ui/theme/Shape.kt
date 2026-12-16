package com.anasexpenses.budget.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// =============================================================================
// Shape scale — single rounded-rect family, no chamfered corners.
// 20-dp is the card radius; inputs use 10 to read as "writable".
// =============================================================================

val ShapeXs = RoundedCornerShape(6.dp)   // chips, small buttons
val ShapeSm = RoundedCornerShape(10.dp)  // input fields
val ShapeMd = RoundedCornerShape(20.dp)  // cards, bottom sheets
val ShapeLg = RoundedCornerShape(24.dp)  // FAB, dialog containers
val ShapeXl = RoundedCornerShape(28.dp)  // full-screen sheets
val ShapeButton = RoundedCornerShape(14.dp) // buttons — softer than inputs, not a full pill
val ShapeSheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) // bottom sheets

val BudgetShapes: Shapes = Shapes(
    extraSmall = ShapeXs,
    small      = ShapeSm,
    medium     = ShapeMd,
    large      = ShapeLg,
    extraLarge = ShapeXl,
)
