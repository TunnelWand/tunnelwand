package com.tunnelwand.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val TwShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Named shape tokens for direct use in components. */
object TwCornerRadius {
    val None = RoundedCornerShape(0.dp)
    val ExtraSmall = RoundedCornerShape(6.dp)
    val Small = RoundedCornerShape(12.dp)
    val Medium = RoundedCornerShape(18.dp)
    val Large = RoundedCornerShape(28.dp)
    val ExtraLarge = RoundedCornerShape(32.dp)
    val Full = RoundedCornerShape(50)
}
