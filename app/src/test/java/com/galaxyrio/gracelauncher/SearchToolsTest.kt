package com.galaxyrio.gracelauncher

import com.galaxyrio.gracelauncher.data.CurrencyRate
import com.galaxyrio.gracelauncher.data.SearchTools
import com.galaxyrio.gracelauncher.data.ToolResult
import org.junit.Assert.*
import org.junit.Test

class SearchToolsTest {
    @Test fun emailAndWebsiteRequireWholeValidTargets() {
        assertEquals(ToolResult.Email("hello+dev@example.com"), SearchTools.quickAction(" hello+dev@example.com "))
        assertEquals(ToolResult.Website("https://example.org/abc?x=2&y=1"), SearchTools.quickAction("example.org/abc?x=2&y=1"))
        assertEquals(ToolResult.Website("http://localhost:8080/"), SearchTools.quickAction("http://localhost:8080/"))
        assertEquals(ToolResult.Website("https://xn--fsqu00a.xn--fiqs8s"), SearchTools.quickAction("例子.中国"))
        for (invalid in listOf("grace", "abc@", "a@b", ".abc@example.org", "foo@bar.com?bcc=evil@example.org",
            "someone@example.org\ninjection", "http://x:y@example.org", "https://bad.example:99999",
            "a..b.com", "mailto:a@example.org", "file:///sdcard", "javascript:foo()", "https:///foo", "https://",
            "abc def.com", "v1.4.2", "1.0", "invoice.pdf", "旅行照片.jpg", "123456789", "1".repeat(100_000))) {
            assertNull(invalid, SearchTools.quickAction(invalid))
        }
    }

    @Test fun localAndTwelveHourTimeDoNotMatchBareNumbersOrInvalidMinutes() {
        assertEquals(ToolResult.Alarm(23, 15), SearchTools.quickAction("23:15"))
        assertEquals(ToolResult.Alarm(7, 30), SearchTools.quickAction("7：30"))
        assertEquals(ToolResult.Alarm(14, 20), SearchTools.quickAction("2:20 PM"))
        assertEquals(ToolResult.Alarm(0, 0), SearchTools.quickAction("12am"))
        assertEquals(ToolResult.Alarm(12, 0), SearchTools.quickAction("12 PM"))
        assertEquals(ToolResult.Alarm(15, 30), SearchTools.quickAction("下午3点半"))
        assertEquals(ToolResult.Alarm(8, 5), SearchTools.quickAction("早上8点5分"))
        listOf("07", "0730", "12:1", "24:00", "1:60", "15:00pm", "9pm am").forEach {
            assertNull(it, SearchTools.quickAction(it))
        }
    }

    @Test fun timersRespectAndroidLimitsAndRequireACompleteDuration() {
        assertEquals(ToolResult.Timer(660), SearchTools.quickAction("11 min"))
        assertEquals(ToolResult.Timer(30), SearchTools.quickAction("30s"))
        assertEquals(ToolResult.Timer(3662), SearchTools.quickAction("1小时1分2秒"))
        assertEquals(ToolResult.Timer(5400), SearchTools.quickAction("1h30m"))
        assertEquals(ToolResult.Timer(90), SearchTools.quickAction("1m30s"))
        assertEquals(ToolResult.Timer(1800), SearchTools.quickAction("半小时"))
        assertEquals(ToolResult.Timer(90), SearchTools.quickAction("1.5 minutes"))
        assertEquals(ToolResult.Timer(86400), SearchTools.quickAction("24 hours"))
        listOf("24 h 1 sec", "0秒", "5 hrs 2 hours", "10 s 1 hour", "0.5s", "3 m", "10 sec video").forEach {
            assertNull(it, SearchTools.quickAction(it))
        }
    }

    @Test fun supportsLocalAliasesAndExplicitUnitTargets() {
        val cases = mapOf(
            "1 km to m" to "1000 m", "12 in > ft" to "1 ft", "1 米 >> 厘米" to "100 cm",
            "14 ft - m" to "4.2672 m", "10 m in cm" to "1000 cm", "1千克转斤" to "2 斤",
            "1kg→g" to "1000 g", "2 h = min" to "120 min", "1.5天换算成小时" to "36 h",
            "36km/h to m/s" to "10 m/s", "10亩转公顷" to "0.666666666667 ha",
            "1 m² to cm^2" to "10000 cm²", "1 m³ to L" to "1000 L", "1 kcal to kJ" to "4.184 kJ"
        )
        for ((input, expected) in cases) assertEquals(input, listOf(expected), SearchTools.convert(input)?.values)
    }

    @Test fun offsetScalesAndCaseSensitiveDataSizes() {
        val cases = mapOf(
            "32 °F to °C" to "0 °C", "0 ℃ to K" to "273.15 K", "0 K to C" to "-273.15 °C",
            "-40C to F" to "-40 °F", "212℉转换为摄氏度" to "100 °C",
            "1 MB to B" to "1000000 B", "1 MiB to B" to "1048576 B",
            "8 Mb to MB" to "1 MB", "8 b to B" to "1 B", "8 Mib to MiB" to "1 MiB"
        )
        for ((input, expected) in cases) assertEquals(input, listOf(expected), SearchTools.convert(input)?.values)
    }

    @Test fun missingTargetReturnsAlternativesButWrongDimensionsDoNotMatch() {
        assertTrue(SearchTools.convert("1 m")!!.values.containsAll(listOf("100 cm", "1000 mm")))
        assertTrue(SearchTools.convert("12.5 kg")!!.values.contains("12500 g"))
        for (invalid in listOf("1 kg to m", "100 USD to kg", "m to cm", "100", "1h30m", "1 m = ",
            "1e999 cm", "1 ft to ft", "7:30", "2+2", "2*3 km", "km 3", "2".repeat(50_000) + "m")) {
            assertNull(invalid, SearchTools.convert(invalid))
        }
    }

    private val date = "2026-05-11"
    private val rates = listOf(CurrencyRate("EUR", 1.0, date), CurrencyRate("USD", 1.25, date),
        CurrencyRate("CNY", 7.5, date), CurrencyRate("JPY", 150.0, date))

    @Test fun currencyQueriesUseOnlyRatesFromTheSameDay() {
        val tenDollars = ToolResult.Conversion(listOf("60 CNY"), date)
        for (query in listOf("10 USD to CNY", "$10 > 人民币", "10美元换人民币", "USD 10 -> RMB", "10 usd cny")) {
            assertTrue(query, SearchTools.isCurrencyQuery(query))
            assertEquals(query, tenDollars, SearchTools.currency(query, rates))
        }
        assertTrue(SearchTools.currency("10美元", rates)!!.values.containsAll(listOf("8 EUR", "60 CNY", "1200 JPY")))
        assertEquals(listOf("6 CNY"), SearchTools.currency("美元兑人民币", rates)?.values)
        assertEquals(listOf("6 CNY"), SearchTools.currency("USD/CNY", rates)?.values)
        assertEquals(listOf("6000 CNY"), SearchTools.currency("1,000美元等于多少人民币", rates)?.values)
        val changed = rates + CurrencyRate("CNY", 7.6, "2026-05-12")
        assertNull(SearchTools.currency("10USD to CNY", changed))
        assertNull(SearchTools.currency("10USD to CNY", emptyList()))
        assertNull(SearchTools.currency("10USD to CNY", rates + CurrencyRate("USD", 0.0, date)))
    }

    @Test fun unrelatedQueriesShouldNotFetchRates() {
        for (input in listOf("12 jpg", "1234", "14 lb", "2 km to m", "1 USD to USD", "usd", "USD file",
            "1 USD to kWh", "2026-01-02", "abc@example.org", "88元.pdf", "10.2.3.6")) {
            assertFalse(input, SearchTools.isCurrencyQuery(input))
        }
    }
}
