package io.github.dbkellogg.kmplete.controls

import kotlin.test.Test
import kotlin.test.assertEquals

class MultiLineHeightTest {
    private val line = 22.0
    private val insets = 22.0

    @Test
    fun emptyTextGetsMinLines() {
        assertEquals(3 * line + insets, multiLineHeight(0.0, line, minLines = 3, maxLines = 6))
    }

    @Test
    fun growsWithTheText() {
        assertEquals(4 * line + insets, multiLineHeight(4 * line + insets, line, minLines = 3, maxLines = 6))
    }

    @Test
    fun stopsAtMaxLinesThenScrolls() {
        assertEquals(6 * line + insets, multiLineHeight(20 * line + insets, line, minLines = 3, maxLines = 6))
    }

    @Test
    fun neverBelowATouchTarget() {
        assertEquals(MIN_HEIGHT, multiLineHeight(0.0, 10.0, minLines = 1, maxLines = 4))
    }
}
