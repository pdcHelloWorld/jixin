package com.example

import com.example.data.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateBetaTest {

    @Test
    fun isBetaRelease_detectsTagTitleAndFlag() {
        assertTrue(AppUpdateManager.isBetaRelease("v1.4.3-beta.1", "邮信订单 v1.4.3-beta.1"))
        assertTrue(AppUpdateManager.isBetaRelease("v1.4.3-BETA", "测试版"))
        assertTrue(AppUpdateManager.isBetaRelease("v1.4.3", "邮信订单 v1.4.3 beta"))
        assertTrue(AppUpdateManager.isBetaRelease("v1.4.3beta2"))
        assertTrue(AppUpdateManager.isBetaRelease("v1.4.3", "正式标题", prereleaseFlag = true))
        assertFalse(AppUpdateManager.isBetaRelease("v1.4.2", "邮信订单 v1.4.2", prereleaseFlag = false))
        assertFalse(AppUpdateManager.isBetaRelease("v1.4.2", "alphabet release", prereleaseFlag = false))
    }

    @Test
    fun compareVersions_handlesBetaPrereleaseOrdering() {
        assertTrue(AppUpdateManager.compareVersions("1.4.3-beta.1", "1.4.2") > 0)
        assertTrue(AppUpdateManager.compareVersions("1.4.2", "1.4.2-beta.1") > 0)
        assertTrue(AppUpdateManager.compareVersions("1.4.2-beta.1", "1.4.2") < 0)
        assertTrue(AppUpdateManager.compareVersions("1.4.2-beta.2", "1.4.2-beta.1") > 0)
        assertTrue(AppUpdateManager.compareVersions("1.4.2-beta.10", "1.4.2-beta.2") > 0)
        assertTrue(AppUpdateManager.compareVersions("1.4.3beta2", "1.4.3beta1") > 0)
        assertEquals(0, AppUpdateManager.compareVersions("1.4.2-beta.1", "v1.4.2-beta.1"))
    }

    @Test
    fun parseReleasesAtomEntries_filtersBetaWhenDisabled() {
        val atomXml = """
            <feed>
              <entry>
                <link href="https://github.com/pdcHelloWorld/jixin/releases/tag/v1.4.3-beta.1"/>
                <title>邮信订单 v1.4.3-beta.1</title>
                <updated>2026-12-31T02:00:00Z</updated>
                <content>Beta notes</content>
              </entry>
              <entry>
                <link href="https://github.com/pdcHelloWorld/jixin/releases/tag/v1.4.2"/>
                <title>邮信订单 v1.4.2</title>
                <updated>2026-12-30T02:00:00Z</updated>
                <content>Stable notes</content>
              </entry>
            </feed>
        """.trimIndent()

        val entries = AppUpdateManager.parseReleasesAtomEntries(atomXml)
        assertEquals(2, entries.size)
        assertTrue(entries[0].isBeta)
        assertFalse(entries[1].isBeta)

        val stableOnly = AppUpdateManager.selectBestCandidate(entries, includeBeta = false)
        assertNotNull(stableOnly)
        assertEquals("v1.4.2", stableOnly!!.tagName)

        val withBeta = AppUpdateManager.selectBestCandidate(entries, includeBeta = true)
        assertNotNull(withBeta)
        assertEquals("v1.4.3-beta.1", withBeta!!.tagName)

        val onlyBetas = listOf(entries[0])
        assertNull(AppUpdateManager.selectBestCandidate(onlyBetas, includeBeta = false))
    }
}
