package io.github.dbkellogg.kmplete.controls

import kotlin.test.Test
import kotlin.test.assertFailsWith

class LinesTest {
    @Test
    fun oneLineAndMoreAreFine() {
        checkLines(TextKind.Text, 1, 1)
        checkLines(TextKind.Text, 3, 6)
        checkLines(TextKind.Password, 1, 1)
    }

    @Test
    fun minAboveMaxFails() {
        assertFailsWith<IllegalArgumentException> { checkLines(TextKind.Text, 4, 2) }
        assertFailsWith<IllegalArgumentException> { checkLines(TextKind.Text, 0, 2) }
    }

    @Test
    fun passwordsAreOneLine() {
        assertFailsWith<IllegalArgumentException> { checkLines(TextKind.Password, 1, 3) }
        assertFailsWith<IllegalArgumentException> { checkLines(TextKind.NewPassword, 1, 2) }
    }
}
