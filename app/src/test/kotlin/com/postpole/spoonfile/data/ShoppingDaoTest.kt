package com.postpole.spoonfile.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShoppingDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: ShoppingDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        dao = db.shoppingDao()
    }

    @After
    fun tearDown() = db.close()

    private fun item(id: Long, text: String, checked: Boolean = false) =
        ShoppingItemEntity(id = id, text = text, checked = checked, position = id.toInt(), createdAt = 1)

    @Test
    fun getChecked_returnsOnlyChecked_orderedById() = runTest {
        dao.insertAll(listOf(item(3, "c", true), item(1, "a", true), item(2, "b")))
        assertEquals(listOf(1L, 3L), dao.getChecked().map { it.id })
    }

    @Test
    fun delete_removesOneRow() = runTest {
        dao.insertAll(listOf(item(1, "a"), item(2, "b")))
        dao.delete(1)
        assertEquals(listOf(2L), dao.getAll().map { it.id })
        assertEquals(null, dao.getById(1))
    }

    @Test
    fun insertAllIgnore_skipsExistingId() = runTest {
        dao.insertAll(listOf(item(1, "original")))
        dao.insertAllIgnore(listOf(item(1, "other"), item(2, "new")))
        assertEquals(listOf("original", "new"), dao.getAll().map { it.text })
    }
}
