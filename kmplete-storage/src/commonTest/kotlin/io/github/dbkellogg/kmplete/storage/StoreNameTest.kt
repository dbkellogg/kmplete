package io.github.dbkellogg.kmplete.storage

import kotlin.test.Test
import kotlin.test.assertFailsWith

class StoreNameTest {
    @Test
    fun rejectsBadNames() {
        for (name in listOf("", "has space", "slash/name", "x".repeat(65))) {
            assertFailsWith<IllegalArgumentException>(name) { SecureStorage(name) }
        }
    }
}
