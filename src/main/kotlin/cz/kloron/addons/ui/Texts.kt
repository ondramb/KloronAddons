package cz.kloron.addons.ui

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import java.util.Optional

/** Helpers for changing the text of chat components while keeping their colours. */
object Texts {
    /** The component as plain text plus the style of every character ("§" codes become styles). */
    class Flat(val text: String, val styles: List<Style>)

    fun flatten(component: Component): Flat {
        val styles = ArrayList<Style>()
        val text = StringBuilder()
        component.visit(FormattedText.StyledContentConsumer<Unit> { base, s ->
            var style = base
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch == '§' && i + 1 < s.length) {
                    val fmt = ChatFormatting.getByCode(s[i + 1])
                    if (fmt != null) style = if (fmt == ChatFormatting.RESET) base else style.applyLegacyFormat(fmt)
                    i += 2
                    continue
                }
                styles += style
                text.append(ch)
                i++
            }
            Optional.empty()
        }, Style.EMPTY)
        return Flat(text.toString(), styles)
    }

    /** Builds a component again, joining neighbouring characters with the same style. */
    fun build(text: String, styles: List<Style>): MutableComponent {
        val out = Component.empty()
        var start = 0
        for (i in 1..text.length) {
            if (i == text.length || styles[i] != styles[start]) {
                out.append(Component.literal(text.substring(start, i)).withStyle(styles[start]))
                start = i
            }
        }
        return out
    }

    /**
     * Replaces every match of [regex] using [replace] (return null to keep the match). The new text
     * gets the style of the first character of the match. Returns the same component if nothing changed.
     */
    fun replace(component: Component, regex: Regex, replace: (MatchResult) -> String?): Component {
        val flat = flatten(component)
        val matches = regex.findAll(flat.text).toList()
        if (matches.isEmpty()) return component
        val text = StringBuilder()
        val styles = ArrayList<Style>()
        var pos = 0
        var changed = false
        for (m in matches) {
            val new = replace(m) ?: continue
            changed = true
            text.append(flat.text, pos, m.range.first)
            styles.addAll(flat.styles.subList(pos, m.range.first))
            text.append(new)
            repeat(new.length) { styles += flat.styles[m.range.first] }
            pos = m.range.last + 1
        }
        if (!changed) return component
        text.append(flat.text, pos, flat.text.length)
        styles.addAll(flat.styles.subList(pos, flat.text.length))
        return build(text.toString(), styles)
    }

    // ---- short numbers -------------------------------------------------------------------------
    private val bigNumber = Regex("(?<![\\d.,])\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?(?![\\d,])")

    /** "1,250,000" -> "1.25M", "12,500" -> "12.5k". Numbers below 10,000 stay as they are. */
    fun shortNumbers(component: Component): Component = replace(component, bigNumber) { m ->
        val v = m.value.replace(",", "").toDoubleOrNull() ?: return@replace null
        if (v < 10_000) null else short(v)
    }

    fun short(v: Double): String {
        val (n, unit) = when {
            v >= 1e9 -> v / 1e9 to "B"
            v >= 1e6 -> v / 1e6 to "M"
            else -> v / 1e3 to "k"
        }
        val digits = if (n >= 100) 0 else if (n >= 10) 1 else 2
        val s = "%.${digits}f".format(java.util.Locale.ROOT, n)
        // only zeros after the decimal point go ("520" must stay "520", not "52")
        return (if ('.' in s) s.trimEnd('0').trimEnd('.') else s) + unit
    }

    /** [short], but whole coins below 1,000. */
    fun coins(v: Double) = if (v < 1000) "%.0f".format(java.util.Locale.ROOT, v) else short(v)

    /** Self-check of [short] (dev runs). */
    fun checkShort() {
        val cases = mapOf(520_393_485.0 to "520M", 100_000_000.0 to "100M", 200_000.0 to "200k", 1_250_000.0 to "1.25M",
            12_500.0 to "12.5k", 45_480.0 to "45.5k", 10_000.0 to "10k", 2_000_000_000.0 to "2B")
        for ((v, want) in cases) check(short(v) == want) { "short($v) = ${short(v)}, want $want" }
    }
}
