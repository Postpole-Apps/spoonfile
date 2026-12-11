package com.postpole.spoonfile.domain

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.postpole.spoonfile.ui.shopping.AisleKeywords
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Runs against the real keyword string arrays of each locale. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AisleClassifierTest {
    private fun classifier() =
        AisleKeywords.load(ApplicationProvider.getApplicationContext<Context>().resources)

    private fun check(c: AisleClassifier, aisle: Aisle, vararg lines: String) =
        lines.forEach { assertEquals(it, aisle, c.classify(it)) }

    @Test
    fun english_basicSections() {
        val c = classifier()
        check(c, Aisle.PRODUCE, "2 onions", "1 bunch parsley", "3 tomatoes")
        check(c, Aisle.DAIRY, "milk", "2 cups milk", "6 eggs", "1 tbsp butter")
        check(c, Aisle.MEAT_FISH, "chicken thighs", "500 g ground beef")
        check(c, Aisle.BAKERY, "1 loaf bread", "4 bagels")
        check(c, Aisle.PANTRY, "500 g flour", "1 tsp salt", "2 tbsp olive oil")
        check(c, Aisle.FROZEN, "frozen peas", "ice cream")
    }

    @Test
    fun stripsQuantityAndUnitWords() {
        val c = classifier()
        check(c, Aisle.DAIRY, "1 1/2 cups milk", "½ cup cream", "2-3 oz cheese")
        check(c, Aisle.PRODUCE, "250 g mushrooms")
    }

    @Test
    fun pluralFormsMatch() {
        val c = classifier()
        check(c, Aisle.PRODUCE, "strawberries", "2 red onions", "tomatoes")
        check(c, Aisle.MEAT_FISH, "2 steaks")
    }

    @Test
    fun caseIsIgnored() {
        val c = classifier()
        check(c, Aisle.DAIRY, "MILK", "Whole Milk")
        check(c, Aisle.MEAT_FISH, "Chicken Thighs")
    }

    @Test
    fun longestKeywordWins_andFrozenWinsOutright() {
        val c = classifier()
        check(c, Aisle.PANTRY, "peanut butter", "black pepper")
        check(c, Aisle.DAIRY, "cream cheese")
        check(c, Aisle.FROZEN, "frozen spinach")
    }

    @Test
    fun unknownItems_goToOther() {
        val c = classifier()
        check(c, Aisle.OTHER, "batteries", "", "   ", "2")
    }

    @Test
    fun wordsInsideOtherWordsDoNotMatch() {
        // "rice" must not hit "ice", "pea" style substrings must not match inside longer words.
        assertEquals(Aisle.PANTRY, classifier().classify("rice"))
        assertEquals(Aisle.OTHER, classifier().classify("slicer"))
    }

    @Test
    @Config(sdk = [34], qualifiers = "de")
    fun german() {
        val c = classifier()
        check(c, Aisle.PRODUCE, "2 Zwiebeln", "500 g Kartoffeln")
        check(c, Aisle.DAIRY, "Milch", "6 Eier")
        check(c, Aisle.MEAT_FISH, "Hähnchen")
        check(c, Aisle.BAKERY, "Brot")
        check(c, Aisle.PANTRY, "500 g Mehl")
        check(c, Aisle.FROZEN, "Eis")
    }

    @Test
    @Config(sdk = [34], qualifiers = "es")
    fun spanish() {
        val c = classifier()
        check(c, Aisle.PRODUCE, "2 cebollas")
        check(c, Aisle.DAIRY, "leche", "4 huevos")
        check(c, Aisle.MEAT_FISH, "pollo")
        check(c, Aisle.BAKERY, "pan")
        check(c, Aisle.PANTRY, "harina")
        check(c, Aisle.FROZEN, "helado")
    }

    @Test
    @Config(sdk = [34], qualifiers = "fr")
    fun french() {
        val c = classifier()
        check(c, Aisle.PRODUCE, "2 oignons", "4 pommes de terre")
        check(c, Aisle.DAIRY, "lait", "6 œufs")
        check(c, Aisle.MEAT_FISH, "poulet")
        check(c, Aisle.BAKERY, "pain")
        check(c, Aisle.PANTRY, "200 g de farine", "2 c. à soupe d'huile d'olive")
        check(c, Aisle.FROZEN, "glace")
    }

    @Test
    @Config(sdk = [34], qualifiers = "it")
    fun italian() {
        val c = classifier()
        check(c, Aisle.PRODUCE, "cipolla")
        check(c, Aisle.DAIRY, "latte", "uova")
        check(c, Aisle.MEAT_FISH, "pollo")
        check(c, Aisle.BAKERY, "pane")
        check(c, Aisle.PANTRY, "farina")
        check(c, Aisle.FROZEN, "gelato")
    }

    @Test
    @Config(sdk = [34], qualifiers = "pt-rBR")
    fun portuguese() {
        val c = classifier()
        check(c, Aisle.PRODUCE, "2 cebolas")
        check(c, Aisle.DAIRY, "leite", "3 ovos")
        check(c, Aisle.MEAT_FISH, "frango")
        check(c, Aisle.BAKERY, "pão")
        check(c, Aisle.PANTRY, "farinha")
        check(c, Aisle.FROZEN, "sorvete")
    }
}
