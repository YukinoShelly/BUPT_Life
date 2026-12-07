package io.github.yukinoshelly.buptlife.core.designsystem

import androidx.compose.ui.graphics.Color
import io.github.yukinoshelly.buptlife.core.designsystem.theme.CoursePalette
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ColorContrastTest {
    private fun linearize(channel: Float): Double =
        if (channel <= 0.03928f) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearize(color.red) + 0.7152 * linearize(color.green) + 0.0722 * linearize(color.blue)

    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = relativeLuminance(a)
        val l2 = relativeLuminance(b)
        val bright = maxOf(l1, l2)
        val dark = minOf(l1, l2)
        return (bright + 0.05) / (dark + 0.05)
    }

    @Test
    fun allTwelveCourseColorsPassWcagAAInLightAndDarkModes() {
        CoursePalette.light.forEachIndexed { idx, pair ->
            val ratio = contrastRatio(pair.container, pair.content)
            assertTrue("Light palette #$idx contrast $ratio < 4.5", ratio >= 4.5)
        }
        CoursePalette.dark.forEachIndexed { idx, pair ->
            val ratio = contrastRatio(pair.container, pair.content)
            assertTrue("Dark palette #$idx contrast $ratio < 4.5", ratio >= 4.5)
        }
    }
}
