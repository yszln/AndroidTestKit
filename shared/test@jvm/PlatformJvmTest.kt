package com.yszln.android.androidkit

import kotlin.test.Test
import kotlin.test.assertTrue

class PlatformJvmTest {
    @Test
    fun `jvm runtime version is reported`() {
        assertTrue(System.getProperty("java.version").orEmpty().isNotBlank())
    }
}
