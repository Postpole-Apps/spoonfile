package com.postpole.spoonfile.domain

import com.postpole.spoonfile.data.RecipeWithDetails
import com.postpole.spoonfile.data.RecipeEntity
import com.postpole.spoonfile.ui.recipe.RecipeDetailUiState
import org.junit.Assert.assertEquals
import org.junit.Test

class UnitConverterTest {
    private fun metric(line: String) = UnitConverter.convert(line, UnitSystem.METRIC)
    private fun us(line: String) = UnitConverter.convert(line, UnitSystem.US)

    @Test fun asWritten_returnsTheLineUnchanged() {
        for (line in listOf("2 cups milk", "1 lb butter", "250 g sugar", "salt to taste", "")) {
            assertEquals(line, UnitConverter.convert(line, UnitSystem.AS_WRITTEN))
        }
    }

    // --- US to metric -------------------------------------------------------------------------

    @Test fun cupsToMl() = assertEquals("475 ml milk", metric("2 cups milk"))
    @Test fun oneCupToMl() = assertEquals("235 ml water", metric("1 cup water"))
    @Test fun tbspToMl() = assertEquals("15 ml olive oil", metric("1 tbsp olive oil"))
    @Test fun tspToMl() = assertEquals("5 ml vanilla", metric("1 tsp vanilla"))
    @Test fun flOzToMl() = assertEquals("30 ml juice", metric("1 fl oz juice"))
    @Test fun flOzAsTwoWordsWithDot() = assertEquals("59 ml juice", metric("2 fl. oz juice"))
    @Test fun fluidOunces() = assertEquals("59 ml juice", metric("2 fluid ounces juice"))
    @Test fun pintToMl() = assertEquals("475 ml stock", metric("1 pint stock"))
    @Test fun quartToMl() = assertEquals("945 ml stock", metric("1 quart stock"))
    @Test fun quartsOverALitreShowLitres() = assertEquals("1.89 l stock", metric("2 quarts stock"))
    @Test fun ozToG() = assertEquals("28 g cheese", metric("1 oz cheese"))
    @Test fun halfAndHalfOzRoundsUp() = assertEquals("43 g cheese", metric("1.5 oz cheese"))
    @Test fun lbToG() = assertEquals("454 g butter", metric("1 lb butter"))
    @Test fun lbsOverAKiloShowKg() = assertEquals("2.27 kg potatoes", metric("5 lbs potatoes"))
    @Test fun unitWithTrailingDot() = assertEquals("454 g butter", metric("1 lb. butter"))
    @Test fun unitIsCaseInsensitive() = assertEquals("454 g Butter", metric("1 LB Butter"))

    // --- metric to US -------------------------------------------------------------------------

    @Test fun gToOz() = assertEquals("8.8 oz sugar", us("250 g sugar"))
    @Test fun attachedUnit() = assertEquals("8.8 oz sugar", us("250g sugar"))
    @Test fun kgToLb() = assertEquals("2.2 lb potatoes", us("1 kg potatoes"))
    @Test fun smallGramsStayInOunces() = assertEquals("0.4 oz salt", us("10 g salt"))
    @Test fun mlToCups() = assertEquals("1 cup milk", us("240 ml milk"))
    @Test fun mlToFractionOfCup() = assertEquals("1/2 cup milk", us("120 ml milk"))
    @Test fun mlToTablespoons() = assertEquals("2 tbsp oil", us("30 ml oil"))
    @Test fun mlToTeaspoons() = assertEquals("1 tsp vanilla", us("5 ml vanilla"))
    @Test fun litreToCups() = assertEquals("4 1/4 cups water", us("1 l water"))

    // --- quantities ---------------------------------------------------------------------------

    @Test fun simpleFraction() = assertEquals("120 ml milk", metric("1/2 cup milk"))
    @Test fun mixedNumber() = assertEquals("355 ml milk", metric("1 1/2 cups milk"))
    @Test fun unicodeFraction() = assertEquals("120 ml milk", metric("½ cup milk"))
    @Test fun mixedUnicodeFraction() = assertEquals("355 ml milk", metric("1½ cups milk"))
    @Test fun decimal() = assertEquals("43 g cheese", metric("1.5 oz cheese"))

    // --- left as written ----------------------------------------------------------------------

    @Test fun noQuantity_isUntouched() {
        assertEquals("salt to taste", metric("salt to taste"))
        assertEquals("salt to taste", us("salt to taste"))
    }

    @Test fun noUnit_isUntouched() {
        assertEquals("2 eggs", metric("2 eggs"))
        assertEquals("3 garlic cloves", us("3 garlic cloves"))
    }

    @Test fun unsupportedUnit_isUntouched() {
        assertEquals("1 can tomatoes", metric("1 can tomatoes"))
        assertEquals("1 pinch salt", us("1 pinch salt"))
        assertEquals("2 dl cream", metric("2 dl cream"))
        assertEquals("1 bunch parsley", metric("1 bunch parsley"))
    }

    @Test fun rangesAreUntouched() = assertEquals("2-3 cups milk", metric("2-3 cups milk"))

    @Test fun quantityOnlyBeforeBracket_isUntouched() = assertEquals("2 (14 oz) cans beans", metric("2 (14 oz) cans beans"))

    @Test fun sameSystemIsUntouched() {
        assertEquals("250 g sugar", metric("250 g sugar"))
        assertEquals("1 l milk", metric("1 l milk"))
        assertEquals("2 cups milk", us("2 cups milk"))
        assertEquals("1 lb butter", us("1 lb butter"))
    }

    @Test fun volumeIsNeverTurnedIntoWeight() {
        assertEquals("1 cup flour", metric("1 cup flour"))
        assertEquals("2 cups all-purpose flour", metric("2 cups all-purpose flour"))
        assertEquals("1/2 cup Sugar", metric("1/2 cup Sugar"))
        assertEquals("1 cup brown sugar", metric("1 cup brown sugar"))
    }

    @Test fun weightIsNeverTurnedIntoVolume() {
        assertEquals("8.8 oz sugar", us("250 g sugar"))
        assertEquals("454 g butter", metric("1 lb butter"))
        assertEquals("1 cup milk", us("240 ml milk"))
    }

    @Test fun wordsThatMerelyStartWithAUnit_areNotUnits() {
        assertEquals("1 gala apple", metric("1 gala apple"))
        assertEquals("2 largeish onions", us("2 largeish onions"))
        assertEquals("1 cupcake", metric("1 cupcake"))
    }

    @Test fun tooSmallToShow_isUntouched() {
        assertEquals("0.1 ml extract", us("0.1 ml extract"))
        assertEquals("1 g saffron", us("1 g saffron"))
    }

    @Test fun lineWithoutLeadingNumber_isUntouched() = assertEquals("a cup of milk", metric("a cup of milk"))

    // --- servings scaling comes first ---------------------------------------------------------

    @Test fun scaledAmountIsConverted() {
        val state = RecipeDetailUiState(
            loading = false,
            details = RecipeWithDetails(RecipeEntity(uid = "u", title = "Pancakes", servings = 2.0, createdAt = 0L, updatedAt = 0L), emptyList(), emptyList(), emptyList()),
            servings = 4.0,
            units = UnitSystem.METRIC,
        )
        assertEquals("475 ml milk", state.ingredientLine("1 cup milk"))
        assertEquals("2 cup milk", state.copy(units = UnitSystem.AS_WRITTEN).ingredientLine("1 cup milk"))
    }

    @Test fun conversionDoesNotAlterItsInput() {
        val line = "2 cups milk"
        metric(line)
        assertEquals("2 cups milk", line)
    }

    @Test fun unitSystem_unknownStoredValueIsAsWritten() {
        assertEquals(UnitSystem.AS_WRITTEN, UnitSystem.fromStored(null))
        assertEquals(UnitSystem.AS_WRITTEN, UnitSystem.fromStored("nope"))
        assertEquals(UnitSystem.METRIC, UnitSystem.fromStored("METRIC"))
    }
}
