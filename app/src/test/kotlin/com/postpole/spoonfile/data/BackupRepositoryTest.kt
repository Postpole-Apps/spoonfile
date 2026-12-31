package com.postpole.spoonfile.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BackupRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var imagesDir: File
    private lateinit var images: ImageStore
    private lateinit var repo: BackupRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        imagesDir = File(tmp.root, "files/images").also { it.mkdirs() }
        images = ImageStore(imagesDir)
        repo = BackupRepository(db, images)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun addRecipe(uid: String, title: String, image: String? = null, categories: List<Long> = emptyList()) =
        db.recipeDao().upsertWithChildren(
            RecipeEntity(
                uid = uid, title = title, description = "d \"quoted\"\nnewline ₹ 日本語", servings = 4.0, servingsText = "4 people",
                prepMinutes = 5, notes = "n", sourceUrl = "https://example.com/$uid", imageFile = image, rating = 3,
                favorite = true, origin = RecipeOrigin.WEB, createdAt = 10, updatedAt = 20,
            ),
            listOf(IngredientEntity(position = 0, text = "For the sauce", isHeader = true), IngredientEntity(position = 1, text = "2 tomatoes")),
            listOf(StepEntity(position = 0, text = "Chop"), StepEntity(position = 1, text = "Cook")),
            categories,
        )

    private fun export(): ByteArray = ByteArrayOutputStream().also { runBlocking { repo.exportZip(it, now = 1) } }.toByteArray()

    private suspend fun import(bytes: ByteArray) = repo.importZip(ByteArrayInputStream(bytes))

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, bytes) ->
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun entry(zip: ByteArray, name: String): ByteArray? =
        java.util.zip.ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            generateSequence { z.nextEntry }.firstOrNull { it.name == name }?.let { z.readBytes() }
        }

    private data class Snapshot(
        val recipes: List<RecipeEntity>,
        val ingredients: List<IngredientEntity>,
        val steps: List<StepEntity>,
        val categories: List<CategoryEntity>,
        val links: List<RecipeCategoryCrossRef>,
        val shopping: List<ShoppingItemEntity>,
        val plan: List<MealPlanEntryEntity>,
    )

    private suspend fun snapshot() = Snapshot(
        db.recipeDao().allRecipes(), db.recipeDao().allIngredients(), db.recipeDao().allSteps(),
        db.categoryDao().allCategories(), db.recipeDao().allCrossRefs(), db.shoppingDao().getAll(),
        db.mealPlanDao().getAll(),
    )

    @Test
    fun roundTrip_restoresAllTablesAndPhotos() = runBlocking {
        File(imagesDir, "a.jpg").writeBytes(byteArrayOf(1, 2, 3))
        File(imagesDir, "b.jpg").writeBytes(byteArrayOf(9, 8, 7, 6))
        val cat = db.categoryDao().getOrCreate("Dinner")
        val r1 = addRecipe("u1", "Soup", image = "a.jpg", categories = listOf(cat))
        addRecipe("u2", "Salad", image = "b.jpg")
        db.shoppingDao().insertAll(listOf(ShoppingItemEntity(text = "milk", recipeId = r1, position = 1, createdAt = 5)))
        db.mealPlanDao().insertAll(
            listOf(
                MealPlanEntryEntity(date = "2026-11-23", recipeId = r1, position = 0, createdAt = 7),
                MealPlanEntryEntity(date = "2026-11-23", recipeId = r1, position = 1, createdAt = 8),
            ),
        )
        val before = snapshot()
        val zip = export()

        assertTrue(entry(zip, "backup.json") != null)
        assertArrayEquals(byteArrayOf(1, 2, 3), entry(zip, "images/a.jpg"))

        // Different data and photos on the device that must be replaced.
        db.recipeDao().deleteAllRecipes()
        db.categoryDao().deleteAllCategories()
        addRecipe("other", "Other", image = "c.jpg")
        imagesDir.deleteRecursively()
        imagesDir.mkdirs()
        File(imagesDir, "c.jpg").writeBytes(byteArrayOf(5))

        assertEquals(2, import(zip))

        assertEquals(before, snapshot())
        assertArrayEquals(byteArrayOf(1, 2, 3), File(imagesDir, "a.jpg").readBytes())
        assertArrayEquals(byteArrayOf(9, 8, 7, 6), File(imagesDir, "b.jpg").readBytes())
        assertFalse(File(imagesDir, "c.jpg").exists())
        assertEquals(listOf("images"), imagesDir.parentFile!!.list()!!.toList())
    }

    @Test
    fun roundTrip_emptyDatabase() = runBlocking {
        val zip = export()
        addRecipe("x", "x")
        assertEquals(0, import(zip))
        assertEquals(0, db.recipeDao().countNow())
    }

    @Test
    fun export_isVersionedAndNamed() {
        val json = JSONObject(String(entry(export(), "backup.json")!!))
        assertEquals("postpole-backup", json.getString("format"))
        assertEquals(3, json.getInt("version"))
        listOf("recipes", "ingredients", "steps", "categories", "recipeCategories", "shoppingItems", "mealPlanEntries").forEach {
            assertTrue(it, json.has(it))
        }
    }

    @Test
    fun malformedImport_leavesDataAndPhotosUntouched() = runBlocking {
        File(imagesDir, "keep.jpg").writeBytes(byteArrayOf(4, 2))
        val keep = addRecipe("keep", "Keep", image = "keep.jpg")
        db.mealPlanDao().insertAll(listOf(MealPlanEntryEntity(date = "2026-11-24", recipeId = keep, createdAt = 1)))
        val before = snapshot()
        val good = JSONObject(String(entry(export(), "backup.json")!!))

        fun withJson(edit: (JSONObject) -> Unit): ByteArray {
            val copy = JSONObject(good.toString()).also(edit)
            return zipOf("backup.json" to copy.toString().toByteArray(), "images/zzz.jpg" to byteArrayOf(1))
        }
        val badRecipe = JSONObject(good.getJSONArray("recipes").getJSONObject(0).toString())
        val bad = listOf(
            "not a zip".toByteArray(),
            zipOf("other.txt" to byteArrayOf(1)),
            zipOf("backup.json" to "not json".toByteArray()),
            withJson { it.put("format", "other") },
            withJson { it.put("version", 999) },
            withJson { it.remove("steps") },
            withJson { it.put("recipes", org.json.JSONArray().put(badRecipe).put(badRecipe)) },
            withJson { it.getJSONArray("ingredients").getJSONObject(0).put("recipeId", 12345) },
            withJson { it.getJSONArray("recipeCategories").put(JSONObject().put("recipeId", 1).put("categoryId", 77)) },
            withJson { it.getJSONArray("recipes").getJSONObject(0).put("imageFile", "../escape.jpg") },
            withJson { it.getJSONArray("recipes").getJSONObject(0).remove("title") },
            withJson { it.getJSONArray("mealPlanEntries").getJSONObject(0).put("recipeId", 12345) },
            withJson { it.getJSONArray("mealPlanEntries").getJSONObject(0).put("date", "tomorrow") },
            withJson { it.getJSONArray("mealPlanEntries").put(it.getJSONArray("mealPlanEntries").getJSONObject(0)) },
        )
        bad.forEach { bytes ->
            assertThrows(InvalidBackupException::class.java) { runBlocking { import(bytes) } }
        }

        assertEquals(before, snapshot())
        assertArrayEquals(byteArrayOf(4, 2), File(imagesDir, "keep.jpg").readBytes())
        assertEquals(listOf("images"), imagesDir.parentFile!!.list()!!.toList())
    }

    @Test
    fun v1Backup_withoutMealPlanEntries_restoresWithAnEmptyPlan() = runBlocking {
        val r = addRecipe("u1", "Soup")
        val v1 = JSONObject(String(entry(export(), "backup.json")!!)).put("version", 1).also { it.remove("mealPlanEntries") }
        db.mealPlanDao().insertAll(listOf(MealPlanEntryEntity(date = "2026-11-24", recipeId = r, createdAt = 1)))

        assertEquals(1, import(zipOf("backup.json" to v1.toString().toByteArray())))

        assertEquals(listOf("Soup"), db.recipeDao().allRecipes().map { it.title })
        assertEquals(emptyList<MealPlanEntryEntity>(), db.mealPlanDao().getAll())
    }

    @Test
    fun v3Backup_roundTripsLastCookedAt() = runBlocking {
        val cooked = addRecipe("u1", "Soup")
        addRecipe("u2", "Salad")
        db.recipeDao().markCooked(cooked, 12_345)
        val zip = export()
        db.recipeDao().deleteAllRecipes()

        assertEquals(2, import(zip))

        assertEquals(mapOf("Soup" to 12_345L, "Salad" to null), db.recipeDao().allRecipes().associate { it.title to it.lastCookedAt })
    }

    @Test
    fun v1AndV2Backups_restoreWithNullLastCookedAt() = runBlocking {
        val id = addRecipe("u1", "Soup")
        db.recipeDao().markCooked(id, 99)
        val root = JSONObject(String(entry(export(), "backup.json")!!))
        root.getJSONArray("recipes").getJSONObject(0).remove("lastCookedAt")
        for (version in 1..2) {
            val old = JSONObject(root.toString()).put("version", version)
            assertEquals(1, import(zipOf("backup.json" to old.toString().toByteArray())))
            assertEquals(null, db.recipeDao().allRecipes().single().lastCookedAt)
        }
    }

    @Test
    fun restore_isNotCappedByTheFreeLimit() = runBlocking {
        repeat(Limits.FREE_RECIPE_LIMIT + 5) { addRecipe("u$it", "r$it") }
        val zip = export()
        db.recipeDao().deleteAllRecipes()

        assertEquals(Limits.FREE_RECIPE_LIMIT + 5, import(zip))

        assertEquals(Limits.FREE_RECIPE_LIMIT + 5, db.recipeDao().countNow())
        // Over the cap: new recipes stay blocked for free users until Pro.
        val recipes = RecipeRepository(db.recipeDao(), images, Dispatchers.Unconfined)
        assertFalse(recipes.canAdd(isPro = false))
        assertTrue(recipes.canAdd(isPro = true))
    }

    @Test
    fun missingPhotoInArchive_isDroppedNotFatal() = runBlocking {
        File(imagesDir, "a.jpg").writeBytes(byteArrayOf(1))
        addRecipe("u1", "Soup", image = "a.jpg")
        val json = entry(export(), "backup.json")!!
        assertEquals(1, import(zipOf("backup.json" to json)))
        assertEquals(null, db.recipeDao().allRecipes().single().imageFile)
    }

    // --- bounds and rejection reasons ---

    private fun recipeJson(id: Long, edit: JSONObject.() -> Unit = {}) = JSONObject()
        .put("id", id).put("uid", "u$id").put("title", "T").put("rating", 3).put("favorite", false)
        .put("origin", "MANUAL").put("createdAt", 1).put("updatedAt", 1).also(edit)

    private fun backupJson(recipe: JSONObject.() -> Unit = {}, edit: JSONObject.() -> Unit = {}) = JSONObject()
        .put("format", "postpole-backup").put("version", 3).put("exportedAt", 1)
        .put("recipes", org.json.JSONArray().put(recipeJson(1, recipe)))
        .put("ingredients", org.json.JSONArray()).put("steps", org.json.JSONArray())
        .put("categories", org.json.JSONArray()).put("recipeCategories", org.json.JSONArray())
        .put("shoppingItems", org.json.JSONArray()).put("mealPlanEntries", org.json.JSONArray())
        .also(edit)

    private fun parseRecipe(edit: JSONObject.() -> Unit) = repo.parse(backupJson(edit).toString(), emptySet()).recipes.single()

    private fun assertRejected(reason: BackupRejection, json: JSONObject) {
        val e = assertThrows(InvalidBackupException::class.java) { repo.parse(json.toString(), emptySet()) }
        assertEquals(reason, e.reason)
    }

    @Test fun parse_ratingAboveFive_isClampedToFive() = assertEquals(5, parseRecipe { put("rating", 9) }.rating)

    @Test fun parse_negativeRating_isClampedToZero() = assertEquals(0, parseRecipe { put("rating", -1) }.rating)

    @Test fun parse_hugeRating_isClampedToFive() = assertEquals(5, parseRecipe { put("rating", 2_000_000_000) }.rating)

    @Test fun parse_servingsZeroNegativeOrHuge_becomeNull() {
        for (v in listOf(0.0, -4.0, 1e300, 100_000.5)) assertEquals(null, parseRecipe { put("servings", v) }.servings)
    }

    @Test fun parse_servingsValid_isKept() {
        assertEquals(4.0, parseRecipe { put("servings", 4.0) }.servings)
        assertEquals(100_000.0, parseRecipe { put("servings", 100_000.0) }.servings)
    }

    @Test fun parse_negativeOrHugeMinutes_becomeNull() {
        val r = parseRecipe { put("prepMinutes", -1).put("cookMinutes", 1_000_001).put("totalMinutes", Int.MAX_VALUE) }
        assertEquals(listOf(null, null, null), listOf(r.prepMinutes, r.cookMinutes, r.totalMinutes))
    }

    @Test fun parse_validMinutes_areKept() {
        val r = parseRecipe { put("prepMinutes", 0).put("cookMinutes", 25).put("totalMinutes", 1_000_000) }
        assertEquals(listOf(0, 25, 1_000_000), listOf(r.prepMinutes, r.cookMinutes, r.totalMinutes))
    }

    @Test fun parse_titleOver2000Chars_isInvalidData() {
        assertEquals(2000, parseRecipe { put("title", "a".repeat(2000)) }.title.length)
        assertRejected(BackupRejection.INVALID_DATA, backupJson({ put("title", "a".repeat(2001)) }))
    }

    @Test fun parse_stepOver50000Chars_isInvalidData() {
        fun withStep(n: Int) = backupJson().also {
            it.put("steps", org.json.JSONArray().put(
                JSONObject().put("id", 1).put("recipeId", 1).put("position", 0).put("text", "a".repeat(n)).put("isHeader", false),
            ))
        }
        assertEquals(1, repo.parse(withStep(50_000).toString(), emptySet()).steps.size)
        assertRejected(BackupRejection.INVALID_DATA, withStep(50_001))
    }

    @Test fun parse_noteOver500000Chars_isInvalidData() {
        assertEquals(500_000, parseRecipe { put("notes", "a".repeat(500_000)) }.notes!!.length)
        assertRejected(BackupRejection.INVALID_DATA, backupJson({ put("notes", "a".repeat(500_001)) }))
    }

    @Test fun parse_moreThanMaxRecipes_isInvalidData() {
        fun withRecipes(n: Int) = backupJson().put("recipes", org.json.JSONArray().also { a -> for (i in 1..n) a.put(JSONObject().put("id", i)) })
        // Rows are not even mapped (they lack required fields), so only the count check can reject them as such.
        assertRejected(BackupRejection.INVALID_DATA, withRecipes(20_001))
        val e = assertThrows(InvalidBackupException::class.java) { repo.parse(withRecipes(20_001).toString(), emptySet()) }
        assertEquals("Too many rows", e.message)
    }

    @Test fun parse_moreThanMaxIngredients_isInvalidData() {
        val rows = org.json.JSONArray().also { a -> repeat(500_001) { a.put(JSONObject()) } }
        val e = assertThrows(InvalidBackupException::class.java) { repo.parse(backupJson().put("ingredients", rows).toString(), emptySet()) }
        assertEquals("Too many rows", e.message)
        assertEquals(BackupRejection.INVALID_DATA, e.reason)
    }

    @Test fun parse_newerVersion_reasonIsNewerVersion() = assertRejected(BackupRejection.NEWER_VERSION, backupJson(edit = { put("version", 4) }))

    @Test fun parse_wrongFormat_reasonIsNotBackup() = assertRejected(BackupRejection.NOT_BACKUP, backupJson(edit = { put("format", "other") }))

    @Test fun parse_malformedJson_reasonIsInvalidData() {
        val e = assertThrows(InvalidBackupException::class.java) { repo.parse("not json", emptySet()) }
        assertEquals(BackupRejection.INVALID_DATA, e.reason)
    }

    @Test fun parse_versionZero_reasonIsInvalidData() = assertRejected(BackupRejection.INVALID_DATA, backupJson(edit = { put("version", 0) }))

    @Test
    fun importZip_rejectedFile_leavesDatabaseAndPhotosUntouched_andRemovesTempFolder() = runBlocking {
        File(imagesDir, "keep.jpg").writeBytes(byteArrayOf(4, 2))
        addRecipe("keep", "Keep", image = "keep.jpg")
        val before = snapshot()
        val bad = zipOf(
            "images/new.jpg" to byteArrayOf(1, 2, 3),
            "backup.json" to backupJson(edit = { put("version", 99) }).toString().toByteArray(),
        )

        val e = assertThrows(InvalidBackupException::class.java) { runBlocking { import(bad) } }

        assertEquals(BackupRejection.NEWER_VERSION, e.reason)
        assertEquals(before, snapshot())
        assertArrayEquals(byteArrayOf(4, 2), File(imagesDir, "keep.jpg").readBytes())
        assertEquals(listOf("images"), imagesDir.parentFile!!.list()!!.toList())
    }

    @Test
    fun importZip_hostileArchives_areRefused_dataKept_nothingOutsideAppFolder() = runBlocking {
        File(imagesDir, "keep.jpg").writeBytes(byteArrayOf(4, 2))
        addRecipe("keep", "Keep", image = "keep.jpg")
        val before = snapshot()
        val json = backupJson().toString().toByteArray()
        val manyEntries = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("backup.json")); z.write(json); z.closeEntry()
                for (i in 0..20_000) { z.putNextEntry(ZipEntry("junk/$i")); z.closeEntry() }
            }
        }.toByteArray()
        val cases = listOf(
            BackupRejection.INVALID_DATA to zipOf("backup.json" to json, "../evil.jpg" to byteArrayOf(1)),
            BackupRejection.TOO_LARGE to zipOf("backup.json" to json, "images/bomb.jpg" to ByteArray(17 shl 20)),
            BackupRejection.TOO_LARGE to manyEntries,
        )
        val outsideBefore = tmp.root.walkTopDown().toList()
        for ((reason, bytes) in cases) {
            val e = assertThrows(InvalidBackupException::class.java) { runBlocking { import(bytes) } }
            assertEquals(reason, e.reason)
            assertEquals(before, snapshot())
            assertArrayEquals(byteArrayOf(4, 2), File(imagesDir, "keep.jpg").readBytes())
            assertEquals(outsideBefore, tmp.root.walkTopDown().toList())
        }
    }
}
