package cz.kloron.addons.util

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cz.kloron.addons.config.Config
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Share a look as a short text code: General, Custom Theme and Storage Style settings.
 * The code only ever contains these settings - no page names, locks or anything personal.
 */
object ThemeCodes {
    private const val PREFIX = "KA1-"
    private val categories = setOf(Config.Category.GENERAL, Config.Category.CUSTOM_THEME, Config.Category.STORAGE_STYLE)
    // looks only: behaviour settings in the same categories (the update check) never come from a shared code
    private val options get() = Config.options.filter { it.category in categories && it !== Config.updateCheck }

    fun export(): String {
        val root = JsonObject()
        for (o in options) when (o) {
            is Config.Toggle -> root.addProperty(o.key, o.value)
            is Config.Slider -> root.addProperty(o.key, o.value)
            is Config.ColorOption -> root.addProperty(o.key, o.value.toLong() and 0xFFFFFFFFL)
            is Config.Choice -> root.addProperty(o.key, o.label)
            is Config.Info, is Config.Action, is Config.Bind -> {}
        }
        val raw = root.toString().toByteArray()
        val deflater = Deflater(Deflater.BEST_COMPRESSION).apply { setInput(raw); finish() }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf))
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }

    /** Applies a code; returns how many settings were set. Throws on a broken code. */
    fun import(code: String): Int {
        val body = code.trim().removePrefix(PREFIX)
        require(code.trim().startsWith(PREFIX)) { "not a KloronAddons theme code" }
        val bytes = Base64.getUrlDecoder().decode(body)
        val inflater = Inflater().apply { setInput(bytes) }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            out.write(buf, 0, n)
            require(out.size() < 64_000) { "code too long" }
        }
        val root = JsonParser.parseString(out.toString(Charsets.UTF_8)).asJsonObject
        // read every value first: a broken one changes nothing at all
        val changes = ArrayList<() -> Unit>()
        for (o in options) {
            val el = root.get(o.key) ?: continue
            when (o) {
                is Config.Toggle -> el.asBoolean.let { v -> changes += { o.set(v) } }
                is Config.Slider -> el.asInt.let { v -> changes += { o.set(v) } }
                is Config.ColorOption -> el.asLong.toInt().let { v -> changes += { o.set(v) } }
                is Config.Choice -> {
                    val i = o.labels.indexOfFirst { it.equals(el.asString, true) }
                    if (i >= 0) changes += { o.set(i) }
                }
                is Config.Info, is Config.Action, is Config.Bind -> {}
            }
        }
        changes.forEach { it() }
        Config.save()
        return changes.size
    }
}
