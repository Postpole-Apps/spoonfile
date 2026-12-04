package com.postpole.spoonfile.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException

@RunWith(RobolectricTestRunner::class)
class SafeImageLoadingTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: RecipeRepository
    private lateinit var imageDir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        imageDir = File(context.cacheDir, "images-safe-${System.nanoTime()}").also { it.mkdirs() }
        repo = RecipeRepository(db.recipeDao(), ImageStore(imageDir))
    }

    @After
    fun tearDown() {
        db.close()
        imageDir.deleteRecursively()
    }

    @Test
    fun safeDecodeReturnsNullForEachExceptionType() {
        assertNull(RecipeRepository.safeDecode<String> { throw SecurityException("revoked") })
        assertNull(RecipeRepository.safeDecode<String> { throw FileNotFoundException("gone") })
        assertNull(RecipeRepository.safeDecode<String> { throw IllegalArgumentException("bad uri") })
    }

    @Test
    fun safeDecodePassesThroughNormalResult() {
        assertEquals("ok", RecipeRepository.safeDecode { "ok" })
    }

    @Test
    fun loadPhotoForMissingFileIsNull() = runBlocking {
        assertNull(repo.loadPhoto("does-not-exist.jpg", 100))
    }

    @Test
    fun savePhotoFromThrowingResolverReturnsNull() = runBlocking {
        assertNull(repo.savePhotoFrom { throw SecurityException("revoked") })
        assertNull(repo.savePhotoFrom { throw FileNotFoundException("gone") })
        assertNull(repo.savePhotoFrom { throw IllegalArgumentException("bad uri") })
    }
}
