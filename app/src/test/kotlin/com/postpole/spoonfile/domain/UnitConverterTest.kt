package com.postpole.spoonfile.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class UnitConverterTest {
    private fun metric(line: String) = UnitConverter.convert(line, UnitSystem.METRIC)
    private fun us(line: String) = UnitConverter.convert(line, UnitSystem.US)

    @Test
    fun asWrittenIsUnchanged() {
        assertEquals("2 cups milk", UnitConverter.convert("2 cups milk", UnitSystem.AS_WRITTEN))
    }

    @Test
    fun usToMetricVolume() {
        assertEquals("5 ml vanilla", metric("1 tsp vanilla"))
        assertEquals("15 ml oil", metric("1 tbsp oil"))
        assertEquals("30 ml juice", metric("1 fl oz juice"))
        assertEquals("240 ml milk", metric("1 cup milk"))
        assertEquals("475 ml milk", metric("2 cups milk"))
        assertEquals("475 ml cream", metric("1 pint cream"))
        assertEquals("945 ml stock", metric("1 quart stock"))
        assertEquals("1.89 l stock", metric("2 quarts stock"))
    }

    @Test
    fun usToMetricWeight() {
        assertEquals("43 g cheese", metric("1.5 oz cheese"))
        assertEquals("454 g butter", metric("1 lb butter"))
        assertEquals("1.36 kg beef", metric("3 lbs beef"))
    }

    @Test
    fun metricToUsWeight() {
        assertEquals("8.8 oz sugar", us("250 g sugar"))
        assertEquals("2.2 lb potatoes", us("1 kg potatoes"))
        assertEquals("1.1 oz salt", us("30 g salt"))
    }

    @Test
    fun metricToUsVolume() {
        assertEquals("1 tsp vanilla", us("5 ml vanilla"))
        assertEquals("1 tbsp oil", us("15 ml oil"))
        assertEquals("1 cup milk", us("240 ml milk"))
        assertEquals("4.23 cups water", us("1 l water"))
    }

    @Test
    fun unitsAlreadyInTargetSystemStay() {
        assertEquals("250 g sugar", metric("250 g sugar"))
        assertEquals("2 cups milk", us("2 cups milk"))
    }

    @Test
    fun fractionsConvert() {
        assertEquals("120 ml milk", metric("1/2 cup milk"))
        assertEquals("355 ml milk", metric("1 1/2 cups milk"))
        assertEquals("120 ml milk", metric("½ cup milk"))
    }

    @Test
    fun roundingIsSensible() {
        assertEquals("240 ml milk", metric("1 cup milk"))
        assertEquals("43 g cheese", metric("1.5 oz cheese"))
        assertEquals("5 ml salt", metric("1 tsp salt"))
    }

    @Test
    fun dryGoodsByVolumeAreNotGuessed() {
        assertEquals("1 cup flour", metric("1 cup flour"))
        assertEquals("2 cups sugar", metric("2 cups sugar"))
        // Weight is fine: no density needed.
        assertEquals("454 g flour", metric("1 lb flour"))
    }

    @Test
    fun weightAndVolumeAreNeverMixed() {
        assertEquals("1 cup flour", metric("1 cup flour"))
        assertEquals("250 g sugar", metric("250 g sugar"))
        assertEquals("8.8 oz milk", us("250 g milk"))
    }

    @Test
    fun unparseableLinesStayAsWritten() {
        assertEquals("salt to taste", metric("salt to taste"))
        assertEquals("2 eggs", metric("2 eggs"))
        assertEquals("3 cloves garlic", us("3 cloves garlic"))
        assertEquals("2 pinches salt", metric("2 pinches salt"))
        assertEquals("", metric(""))
    }

    @Test
    fun rangesAndPackSizesStayAsWritten() {
        assertEquals("2-3 cups milk", metric("2-3 cups milk"))
        assertEquals("2 (14 oz) cans tomatoes", metric("2 (14 oz) cans tomatoes"))
    }

    @Test
    fun unitVariantsAndPunctuation() {
        assertEquals("454 g butter", metric("1 lb. butter"))
        assertEquals("240 ml milk, warmed", metric("1 Cup milk, warmed"))
        assertEquals("30 ml juice", metric("1 fl. oz. juice"))
        assertEquals("30 ml juice", metric("1 fluid ounce juice"))
        assertEquals("15 ml oil", metric("1 tablespoon oil"))
    }

    @Test
    fun scaledAmountsConvertAfterScaling() {
        assertEquals("475 ml milk", UnitConverter.display("1 cup milk", 2.0, UnitSystem.METRIC))
        assertEquals("907 g butter", UnitConverter.display("1 lb butter", 2.0, UnitSystem.METRIC))
        assertEquals("2 cup milk", UnitConverter.display("1 cup milk", 2.0, UnitSystem.AS_WRITTEN))
    }

    @Test
    fun unitSystemFromStored() {
        assertEquals(UnitSystem.AS_WRITTEN, UnitSystem.fromStored(null))
        assertEquals(UnitSystem.AS_WRITTEN, UnitSystem.fromStored("nonsense"))
        assertEquals(UnitSystem.METRIC, UnitSystem.fromStored("METRIC"))
    }
}
