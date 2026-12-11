package com.postpole.spoonfile.ui.shopping

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.data.AppDatabase
import com.postpole.spoonfile.data.ShoppingItemEntity
import com.postpole.spoonfile.data.ShoppingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ShoppingEditTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: ShoppingRepository
    private lateinit var vm: ShoppingListViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = ShoppingRepository(db.shoppingDao())
        vm = ShoppingListViewModel(repo)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun seed(): List<ShoppingItemEntity> = runBlocking {
        db.shoppingDao().insertAll(
            listOf(
                ShoppingItemEntity(text = "2 onions", position = 0, createdAt = 1),
                ShoppingItemEntity(text = "milk", position = 1, checked = true, createdAt = 2),
                ShoppingItemEntity(text = "rice", position = 2, createdAt = 3),
            ),
        )
        db.shoppingDao().getAll()
    }

    @Test
    fun repository_updateText_keepsIdCheckedAndPosition() = runBlocking {
        val (_, milk, _) = seed()

        assertTrue(repo.updateText(milk.id, "  oat milk "))

        val after = db.shoppingDao().getAll()
        assertEquals(listOf("2 onions", "oat milk", "rice"), after.map { it.text })
        assertEquals(milk.copy(text = "oat milk"), after[1])
        assertEquals(listOf(0, 1, 2), after.map { it.position })
    }

    @Test
    fun repository_updateText_rejectsBlankAndMissing() = runBlocking {
        val (onions, _, _) = seed()

        assertFalse(repo.updateText(onions.id, "   "))
        assertFalse(repo.updateText(9999, "x"))
        assertEquals("2 onions", db.shoppingDao().getById(onions.id)?.text)
    }

    @Test
    fun viewModel_emptyRejected_unchangedNoOp_changedSaved() = runBlocking {
        val (onions, _, _) = seed()

        assertFalse(vm.editItem(onions, "   "))
        assertEquals("2 onions", db.shoppingDao().getById(onions.id)?.text)

        assertTrue(vm.editItem(onions, " 2 onions "))
        assertEquals("2 onions", db.shoppingDao().getById(onions.id)?.text)

        assertTrue(vm.editItem(onions, "3 onions"))
        // The write runs on Room's executor, so poll rather than assume it has landed.
        val expected = listOf("3 onions", "milk", "rice")
        val deadline = System.currentTimeMillis() + 10_000
        while (db.shoppingDao().getAll().map { it.text } != expected && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        assertEquals(expected, db.shoppingDao().getAll().map { it.text })
    }
}
