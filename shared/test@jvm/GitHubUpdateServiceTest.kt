package com.yszln.android.androidkit

import com.yszln.android.androidkit.update.service.GitHubUpdateService
import com.yszln.android.androidkit.update.service.UpdateRequestException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GitHubUpdateServiceTest {
    @Test
    fun `compares version numbers and links only to uploaded Windows assets`() = runBlocking {
        val service = GitHubUpdateService("sample/AndroidKit") { uri ->
            assertEquals("https://api.github.com/repos/sample/AndroidKit/releases/latest", uri.toString())
            """{
              "tag_name":"v1.10.0",
              "assets":[
                {"name":"AndroidKit-1.10.0-windows-setup.exe","state":"uploaded"},
                {"name":"AndroidKit-1.10.0-windows-portable.zip","state":"new"}
              ]
            }"""
        }

        val release = assertNotNull(service.check("1.9.12"))
        assertEquals("1.10.0", release.version)
        assertEquals(
            "https://github.com/sample/AndroidKit/releases/download/v1.10.0/AndroidKit-1.10.0-windows-setup.exe",
            release.installerUrl
        )
        assertNull(release.portableUrl)
        assertNull(service.check("1.10.0"))
        assertNull(service.check("2.0.0"))
    }

    @Test
    fun `reports a release without Windows packages as unavailable`() = runBlocking {
        val service = GitHubUpdateService("sample/AndroidKit") { """{"tag_name":"v1.0.0","assets":[]}""" }
        assertFailsWith<UpdateRequestException> { service.check("0.9.0") }
        Unit
    }

    @Test
    fun `does not offer a prerelease or report it as the latest stable version`() = runBlocking {
        val service = GitHubUpdateService("sample/AndroidKit") {
            """{"tag_name":"v1.0.0-rc","prerelease":true}"""
        }
        assertFailsWith<UpdateRequestException> { service.check("0.9.0") }
        Unit
    }
}
