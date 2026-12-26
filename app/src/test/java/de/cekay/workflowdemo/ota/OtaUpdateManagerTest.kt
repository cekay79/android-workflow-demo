package de.cekay.workflowdemo.ota

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtaUpdateManagerTest {

    @Test
    fun `parseManifestOrReleaseJson parses zero-lag ota-manifest format`() {
        val manifestJson = """
            {
              "versionCode": 2,
              "versionName": "0.2.0",
              "title": "Build #2 (v0.2.0) - Live OTA Test",
              "notes": "Fast R8 build via orphan ota branch",
              "apkFileName": "agy-workflow-demo.apk",
              "apkSizeBytes": 4915200,
              "apkDownloadUrl": "https://raw.githubusercontent.com/cekay79/android-workflow-demo/ota/agy-workflow-demo.apk",
              "publishedAt": "2026-12-26T12:35:00Z"
            }
        """.trimIndent()

        val info = OtaUpdateManager.parseManifestOrReleaseJson(manifestJson, currentVersionCode = 1)

        assertTrue(info.isUpdateAvailable)
        assertEquals(2, info.remoteVersionCode)
        assertEquals("0.2.0", info.remoteVersionName)
        assertEquals("agy-workflow-demo.apk", info.apkFileName)
        assertEquals(4915200L, info.apkSizeBytes)
    }

    @Test
    fun `parseManifestOrReleaseJson marks identical build as up to date`() {
        val manifestJson = """
            {
              "versionCode": 1,
              "versionName": "0.1.0",
              "title": "Build #1 (v0.1.0)",
              "notes": "Initial scaffolding release",
              "apkFileName": "agy-workflow-demo.apk",
              "apkSizeBytes": 4812345,
              "apkDownloadUrl": "https://raw.githubusercontent.com/cekay79/android-workflow-demo/ota/agy-workflow-demo.apk"
            }
        """.trimIndent()

        val info = OtaUpdateManager.parseManifestOrReleaseJson(manifestJson, currentVersionCode = 1)

        assertFalse(info.isUpdateAvailable)
        assertEquals(1, info.remoteVersionCode)
        assertEquals("0.1.0", info.remoteVersionName)
    }
}
