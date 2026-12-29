package com.galaxyrio.gracelauncher.data

import java.math.BigDecimal
import java.math.MathContext
import java.net.IDN
import java.net.URI
import java.text.Normalizer
import java.util.Locale

internal sealed interface ToolResult {
    data class Email(val address: String) : ToolResult
    data class Alarm(val hour: Int, val minute: Int) : ToolResult
    data class Timer(val seconds: Int) : ToolResult
    data class Website(val url: String) : ToolResult
    data class Conversion(val values: List<String>, val date: String? = null) : ToolResult
}

/** One unit of the common reference currency buys [rate] units of [code]. */
internal data class CurrencyRate(val code: String, val rate: Double, val date: String)

internal object SearchTools {
    private val mailbox = Regex("""[\p{L}\d_+.%'-]{1,64}""")
    private val clock = Regex("""(上午|下午|早上|晚上|凌晨|中午)?\s*([0-9]{1,2})(?:[:：]([0-9]{2})|[点點时時](?:([0-9]{1,2})分?|(半))?)?\s*(am|pm)?""", RegexOption.IGNORE_CASE)
    private val duration = Regex("""([0-9]{1,5}(?:\.[0-9]{1,3})?)\s*(hours?|hrs?|h|小时|小時|minutes?|mins?|分钟|分鐘|分|m|seconds?|secs?|s|秒钟|秒鐘|秒)""")
    private val nonDomainSuffix = setOf("pdf", "txt", "md", "csv", "jpg", "jpeg", "gif", "png", "webp", "svg",
        "mp3", "mp4", "mkv", "m4a", "mov", "flac", "xls", "xlsx", "ppt", "pptx", "doc", "docx", "apk",
        "zip", "rar", "exe", "html", "json", "xml", "yaml", "java", "kt", "js", "css", "log", "db")

    fun quickAction(query: String): ToolResult? {
        val text = query.trim()
        if (text.isEmpty() || text.length > 2048) return null
        if (text.length <= 64) {
            alarm(text)?.let { return it }
            timer(text)?.let { return it }
        }
        if (text.any { it.isWhitespace() || it.isISOControl() }) return null
        if ('@' in text && "://" !in text) {
            val name = text.substringBefore('@')
            if (!mailbox.matches(name) || name.startsWith('.') || name.endsWith('.') || ".." in name) return null
            val domain = domainName(text.substringAfter('@')) ?: return null
            return ToolResult.Email("$name@$domain")
        }
        if ('.' !in text && "://" !in text) return null
        val explicit = text.startsWith("https://", true) || text.startsWith("http://", true)
        val url = if (explicit) text else "https://$text"
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val authority = uri.rawAuthority ?: return null
        if ('@' in authority || '%' in authority || authority.endsWith(':')) return null
        val host = authority.substringBefore(':')
        val domain = domainName(host) ?: if (explicit && uri.host != null) host else return null
        if (!explicit && domain.substringAfterLast('.') in nonDomainSuffix) return null
        val normalized = uri.scheme.lowercase() + "://" + domain + url.substringAfter("://").drop(host.length)
        val checked = runCatching { URI(normalized) }.getOrNull() ?: return null
        if (checked.host.isNullOrBlank() || checked.port !in -1..65535 || checked.port == 0) return null
        return ToolResult.Website(checked.toASCIIString())
    }

    private fun domainName(text: String): String? {
        if ('.' !in text || text.length > 253) return null
        val domain = runCatching { IDN.toASCII(text, IDN.USE_STD3_ASCII_RULES).lowercase() }.getOrNull() ?: return null
        val suffix = domain.substringAfterLast('.')
        if (suffix.length < 2 || (!suffix.startsWith("xn--") && !suffix.all { it in 'a'..'z' })) return null
        return domain
    }

    private fun alarm(text: String): ToolResult.Alarm? {
        val parts = clock.matchEntire(text)?.groupValues ?: return null
        if (text.all(Char::isDigit) || (parts[1].isNotEmpty() && parts[6].isNotEmpty())) return null
        val period = parts[1].ifEmpty { parts[6] }
        var hour = parts[2].toInt()
        val minute = parts[3].toIntOrNull() ?: parts[4].toIntOrNull() ?: if (parts[5].isNotEmpty()) 30 else 0
        if (minute > 59 || hour > 23) return null
        if (period.isNotEmpty()) {
            if (hour !in 1..12) return null
            val afternoon = period.equals("pm", true) || period == "下午" || period == "晚上" || period == "中午"
            hour = hour % 12 + if (afternoon) 12 else 0
        }
        return ToolResult.Alarm(hour, minute)
    }

    private fun timer(text: String): ToolResult.Timer? {
        if (text == "半小时" || text == "半小時") return ToolResult.Timer(1800)
        var remaining = text.lowercase()
        var previous = Int.MAX_VALUE
        var millis = 0L
        while (remaining.isNotEmpty()) {
            val part = duration.matchAt(remaining, 0) ?: return null
            val unit = part.groupValues[2]
            val factor = when (unit.first()) {
                'h', '小' -> 3600
                'm', '分' -> 60
                else -> 1
            }
            // A standalone "m" means metres. Accept minutes in compound durations like "1h30m".
            if (factor >= previous || (unit == "m" && previous != 3600 && remaining.length == part.value.length)) return null
            millis += part.groupValues[1].toBigDecimal().movePointRight(3).longValueExact() * factor
            previous = factor
            remaining = remaining.drop(part.value.length).trimStart()
        }
        // AlarmClock.EXTRA_LENGTH is an integral number of seconds, from one second to 24 hours.
        return if (millis in 1000L..86_400_000L && millis % 1000 == 0L) ToolResult.Timer((millis / 1000).toInt()) else null
    }

    private data class Amount(val value: Double, val source: String, val target: String?)

    private val number = Regex("""^([^\d+\-.\s]{0,12})\s*([+-]?(?:(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d{1,3})?)\s*(.*)$""")
    private val separator = Regex("""\s*(?:>>?|→|->|=|-|转换为|换算[成为]|转[为成]?|换成?|兑换?|等于多少|等于|是多少|到)\s*|\s+to\s+""", RegexOption.IGNORE_CASE)
    private val space = Regex("""\s+""")

    private fun amount(query: String, currency: Boolean = false): Amount? {
        if (query.length !in 2..96 || query.none(Char::isDigit)) return null
        val text = Normalizer.normalize(query.trim(), Normalizer.Form.NFKC).replace('−', '-')
        val parts = number.matchEntire(text)?.groupValues ?: return null
        if (!currency && parts[1].isNotEmpty()) return null
        val value = parts[2].replace(",", "").toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        val units = (parts[1] + " " + parts[3]).trim()
        val pair = separator.split(units, limit = 2)
        val source = pair.first().trim()
        val target = pair.getOrNull(1)?.trim()
        if (source.isBlank() || target == "") return null
        return Amount(value, source, target)
    }

    fun convert(query: String): ToolResult.Conversion? {
        val amount = amount(query) ?: return null
        // "in" is also the symbol for inches. Parse "1 in to cm" before "1 m in cm".
        val from = if (amount.target != null) amount.source else amount.source.substringBefore(" in ")
        val to = amount.target ?: amount.source.substringAfter(" in ", "").ifEmpty { null }
        val source = Measurements.lookup(from) ?: return null
        val targets = if (to == null) source.family.filterNot { it === source } else {
            val target = Measurements.lookup(to) ?: return null
            if (target.family !== source.family || target === source) return null
            listOf(target)
        }
        val base = (amount.value - source.zero) * source.factor
        val values = targets.mapNotNull { target ->
            val n = base / target.factor + target.zero
            // Celsius is the reference for the other temperature scales.
            val clean = if (target.zero != 0.0 && kotlin.math.abs(n) < 1e-10) 0.0 else n
            format(clean, target.label)
        }
        return values.takeIf { it.isNotEmpty() }?.let { ToolResult.Conversion(it) }
    }

    private fun currencyPair(query: String): Amount? {
        if (query.length !in 2..96) return null
        val pairOnly = query.none(Char::isDigit)
        val amount = amount(if (pairOnly) "1 " + query.replace('/', '>') else query, currency = true) ?: return null
        val words = space.split(amount.source)
        val from = currencyCode(words.first()) ?: return null
        val to = when {
            words.size == 1 && amount.target == null -> null
            words.size == 1 -> currencyCode(amount.target!!) ?: return null
            words.size == 2 && amount.target == null -> currencyCode(words.last()) ?: return null
            words.size == 3 && words[1].equals("in", true) && amount.target == null -> currencyCode(words.last()) ?: return null
            else -> return null
        }
        if (from == to || (pairOnly && to == null)) return null
        return Amount(amount.value, from, to)
    }

    fun isCurrencyQuery(query: String) = currencyPair(query) != null

    fun currency(query: String, rates: List<CurrencyRate>): ToolResult.Conversion? {
        val amount = currencyPair(query) ?: return null
        val byCode = rates.associateBy { it.code }.filterValues { it.rate.isFinite() && it.rate > 0 }
        val source = byCode[amount.source] ?: return null
        val targets = if (amount.target != null) listOf(amount.target) else {
            listOf("CNY", "USD", "EUR", "GBP", "JPY", "HKD") + byCode.keys.sorted()
        }
        val values = targets.distinct().filterNot { it == source.code }.mapNotNull { code ->
            val target = byCode[code]?.takeIf { it.date == source.date } ?: return@mapNotNull null
            format(amount.value * (target.rate / source.rate), code)
        }
        return values.takeIf { it.isNotEmpty() }?.let { ToolResult.Conversion(it, source.date) }
    }

    // Only recognized currency requests may trigger a rate lookup. Do not mistake arbitrary
    // three-letter queries (e.g. "12 jpg") for a currency code.
    private val codes = "EUR USD JPY CZK DKK GBP HUF PLN RON SEK CHF ISK NOK TRY AUD BRL CAD CNY HKD IDR ILS INR KRW MXN MYR NZD PHP SGD THB ZAR".split(' ').toSet()
    private fun currencyCode(unit: String) = when (val code = unit.uppercase(Locale.ROOT)) {
        "RMB", "元", "人民币", "人民币元", "¥", "CNY¥", "YUAN" -> "CNY"
        "美元", "美金", "US$", "$", "DOLLAR", "DOLLARS" -> "USD"
        "欧元", "€", "EURO", "EUROS" -> "EUR"
        "英镑", "£" -> "GBP"
        "日元", "日圆", "円", "YEN" -> "JPY"
        "港币", "港元", "HK$" -> "HKD"
        "韩元", "韩币", "₩" -> "KRW"
        "澳元", "澳币" -> "AUD"
        "加元", "加币" -> "CAD"
        "新加坡元", "新币" -> "SGD"
        "泰铢" -> "THB"
        "卢比", "₹" -> "INR"
        else -> code.takeIf { it in codes }
    }

    private fun format(n: Double, unit: String): String? {
        if (!n.isFinite()) return null
        val value = BigDecimal.valueOf(n).round(MathContext(12)).stripTrailingZeros()
        val text = if (value.scale() in -12..18) value.toPlainString() else value.toString()
        return "$text $unit"
    }
}

/** Factors convert to the base of each family. The optional zero is the source's
 * reading when its base is zero (e.g. 32 Fahrenheit at 0 Celsius). */
private object Measurements {
    class Measure(val label: String, val factor: Double, val zero: Double, val family: List<Measure>)

    private val names = mutableMapOf<String, Measure>()
    private val dataSymbols = mutableMapOf<String, Measure>()

    private class Family {
        val entries = mutableListOf<Measure>()

        fun unit(label: String, factor: Double, aliases: String, zero: Double = 0.0): Measure {
            val unit = Measure(label, factor, zero, entries)
            entries += unit
            for (alias in aliases.split(' ') + label) names[normalize(alias)] = unit
            return unit
        }
    }

    private fun normalize(name: String) = name.lowercase().replace("²", "2").replace("³", "3").replace("^", "")
    fun lookup(name: String): Measure? = dataSymbols[name] ?: names[normalize(name)]

    init {
        Family().apply {
            unit("m", 1.0, "米 公尺 meter meters metre metres")
            unit("cm", .01, "厘米 公分 centimeter centimeters")
            unit("km", 1000.0, "千米 公里 kilometer kilometers kilometre kilometres")
            unit("ft", .3048, "英尺 foot feet ′ '")
            unit("in", .0254, "英寸 inch inches ″ \"")
            unit("mm", .001, "毫米 公厘 millimeter millimeters")
            unit("mi", 1609.344, "英里 mile miles")
            unit("yd", .9144, "码 yard yards")
            unit("nmi", 1852.0, "海里")
            unit("μm", 1e-6, "微米 um")
            unit("nm", 1e-9, "纳米")
        }
        Family().apply {
            unit("kg", 1.0, "千克 公斤 kilogram kilograms")
            unit("g", .001, "克 gram grams")
            unit("lb", .45359237, "磅 英磅 pound pounds lbs")
            unit("斤", .5, "市斤")
            unit("t", 1000.0, "吨 公吨 tonne tonnes")
            unit("oz", .028349523125, "盎司 ounce ounces")
            unit("mg", 1e-6, "毫克")
            unit("μg", 1e-9, "微克 ug")
        }
        Family().apply {
            unit("s", 1.0, "秒 秒钟 sec secs second seconds")
            unit("min", 60.0, "分钟 分鐘 分 mins minute minutes")
            unit("h", 3600.0, "小时 小時 时 hr hrs hour hours")
            unit("d", 86400.0, "天 日 day days")
            unit("ms", .001, "毫秒 millisecond milliseconds")
            unit("wk", 604800.0, "周 星期 week weeks")
            unit("μs", 1e-6, "微秒 us")
            unit("ns", 1e-9, "纳秒")
        }
        Family().apply {
            unit("°C", 1.0, "C 摄氏度 celsius")
            unit("°F", 5.0 / 9, "F 华氏度 fahrenheit", zero = 32.0)
            unit("K", 1.0, "开尔文 开 kelvin", zero = 273.15)
        }
        Family().apply {
            unit("m²", 1.0, "平方米 平米 sqm")
            unit("km²", 1e6, "平方千米 平方公里")
            unit("ft²", .3048 * .3048, "平方英尺 sqft")
            unit("cm²", 1e-4, "平方厘米")
            unit("mm²", 1e-6, "平方毫米")
            unit("ha", 1e4, "公顷 hectare hectares")
            unit("亩", 2000.0 / 3, "市亩")
            unit("acre", 4046.8564224, "英亩 acres")
            unit("mi²", 1609.344 * 1609.344, "平方英里")
            unit("in²", .0254 * .0254, "平方英寸")
        }
        Family().apply {
            unit("L", 1.0, "升 liter liters litre litres")
            unit("mL", .001, "毫升 cc 立方厘米 cm3")
            unit("m³", 1000.0, "立方米 方")
            unit("US gal", 3.785411784, "美制加仑 加仑 gal gallon gallons")
            unit("US fl oz", .0295735295625, "美制液盎司 floz")
        }
        Family().apply {
            unit("km/h", 1.0, "千米/小时 公里/小时 千米每小时 公里每小时 kph kmh km/hr")
            unit("m/s", 3.6, "米/秒 米每秒 mps")
            unit("mph", 1.609344, "英里/小时 英里每小时 mi/h")
            unit("kn", 1.852, "节 knot knots kt")
        }
        Family().apply {
            unit("J", 1.0, "焦耳 焦 joule joules")
            unit("kJ", 1000.0, "千焦")
            unit("kcal", 4184.0, "千卡 大卡")
            unit("cal", 4.184, "卡 卡路里")
            unit("kWh", 3.6e6, "千瓦时")
            unit("Wh", 3600.0, "瓦时")
        }
        Family().apply {
            // Match bits vs bytes case-sensitively. "MB" and "Mb" differ by a factor of 8.
            dataSymbols["B"] = unit("B", 1.0, "字节 byte bytes")
            dataSymbols["b"] = unit("bit", .125, "比特 位 bits")
            for ((index, prefix) in listOf("k", "M", "G", "T", "P").withIndex()) {
                val decimal = Math.pow(1000.0, index + 1.0)
                val binary = Math.pow(1024.0, index + 1.0)
                val symbol = prefix.uppercase()
                val bytes = unit(prefix + "B", decimal, symbol + "B")
                val bits = unit(prefix + "bit", decimal / 8.0, prefix + "bits")
                dataSymbols[prefix + "B"] = bytes
                dataSymbols[symbol + "B"] = bytes
                dataSymbols[prefix + "b"] = bits
                dataSymbols[symbol + "b"] = bits
                dataSymbols[symbol + "iB"] = unit(symbol + "iB", binary, symbol + "iB")
                dataSymbols[symbol + "ib"] = unit(symbol + "ibit", binary / 8.0, symbol + "ibits")
            }
        }
    }
}
