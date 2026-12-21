package com.example.plex

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppInterfaceMode
import com.example.data.local.PlexStreamCacheLimit
import com.example.data.local.SettingsCategory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlexStreamCacheManagerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PlexStreamCacheManager.init(context, maxBytes = 1024L * 1024L)
        PlexStreamCacheManager.clearCache(context)
    }

    @After
    fun tearDown() {
        PlexStreamCacheManager.clearCache(context)
    }

    @Test
    fun commitAndRetrieveCachedStreamWorks() {
        val key = PlexStreamCacheManager.buildCacheKey("plex:101", "https://plex.local/library/parts/1/file.flac")
        val temp = PlexStreamCacheManager.createTempWriteFile(key)
        assertNotNull(temp)
        temp!!.writeBytes(ByteArray(2048) { 42 })

        assertTrue(PlexStreamCacheManager.commitTempWriteFile(key, temp))
        assertTrue(PlexStreamCacheManager.hasCachedFile(key))
        assertEquals(2048L, PlexStreamCacheManager.getTotalCachedBytes(context))
        assertEquals(1, PlexStreamCacheManager.getCachedFileCount(context))

        val cached = PlexStreamCacheManager.getCachedFile(key)
        assertNotNull(cached)
        assertEquals(2048L, cached!!.length())
    }

    @Test
    fun lruEvictionEnforcesMaxBytesLimit() {
        PlexStreamCacheManager.setMaxCacheBytes(context, maxBytes = 3000L)

        val key1 = PlexStreamCacheManager.buildCacheKey("plex:1", "https://plex.local/parts/1/file.mp3")
        val f1 = PlexStreamCacheManager.createTempWriteFile(key1)!!
        f1.writeBytes(ByteArray(1500) { 1 })
        assertTrue(PlexStreamCacheManager.commitTempWriteFile(key1, f1))
        // Make key1 strictly older than key2
        PlexStreamCacheManager.getCachedFile(key1)?.setLastModified(System.currentTimeMillis() - 10_000L)

        val key2 = PlexStreamCacheManager.buildCacheKey("plex:2", "https://plex.local/parts/2/file.mp3")
        val f2 = PlexStreamCacheManager.createTempWriteFile(key2)!!
        f2.writeBytes(ByteArray(2000) { 2 })
        assertTrue(PlexStreamCacheManager.commitTempWriteFile(key2, f2))

        // Combined 3500 > 3000 so oldest entry (key1) must be evicted
        assertNull(PlexStreamCacheManager.getCachedFile(key1))
        assertNotNull(PlexStreamCacheManager.getCachedFile(key2))
        assertEquals(2000L, PlexStreamCacheManager.getTotalCachedBytes(context))
    }

    @Test
    fun clearCacheRemovesAllFiles() {
        val key = PlexStreamCacheManager.buildCacheKey("plex:9", "https://plex.local/parts/9/file.mp3")
        val temp = PlexStreamCacheManager.createTempWriteFile(key)!!
        temp.writeBytes(ByteArray(512) { 7 })
        assertTrue(PlexStreamCacheManager.commitTempWriteFile(key, temp))
        assertEquals(1, PlexStreamCacheManager.getCachedFileCount(context))

        PlexStreamCacheManager.clearCache(context)
        assertEquals(0, PlexStreamCacheManager.getCachedFileCount(context))
        assertEquals(0L, PlexStreamCacheManager.getTotalCachedBytes(context))
        assertFalse(PlexStreamCacheManager.hasCachedFile(key))
    }

    @Test
    fun cacheLimitEnumAndInterfaceModeNamesAreCorrect() {
        assertEquals("Android", AppInterfaceMode.MODERN.displayName)
        assertEquals(0L, PlexStreamCacheLimit.OFF.maxBytes)
        assertEquals(250L * 1024L * 1024L, PlexStreamCacheLimit.MB_250.maxBytes)
        assertEquals(PlexStreamCacheLimit.MB_100, PlexStreamCacheLimit.OFF.next())
        assertTrue(
            SettingsCategory.entries.containsAll(
                listOf(
                    SettingsCategory.APPEARANCE,
                    SettingsCategory.PLAYBACK,
                    SettingsCategory.LOCAL_MUSIC,
                    SettingsCategory.PLEX,
                    SettingsCategory.SPOTIFY
                )
            )
        )
    }
}
