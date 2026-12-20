package cz.kloron.addons.ui

import com.google.gson.JsonParser
import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.SlayerHud
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvents

/**
 * Music panel: cover, title, artist, previous / play-pause / next and a progress bar for whatever plays
 * on the PC (Spotify, a browser, ...). What plays comes from Windows' media session (the same info the
 * volume flyout shows), read by a small PowerShell script ([media.ps1]) the mod runs in the background
 * while the option is on. The buttons press Windows' media keys. Nothing goes over the network.
 * Clickable while your inventory is open (the mouse is free then); keys in Options > Controls.
 */
object Music {
    private interface User32 : com.sun.jna.Library {
        fun keybd_event(vk: Byte, scan: Byte, flags: Int, extra: com.sun.jna.Pointer?)
    }
    private val windows = System.getProperty("os.name").startsWith("Windows")
    private val user32: User32? by lazy {
        if (!windows) null
        else try { com.sun.jna.Native.load("user32", User32::class.java) } catch (e: Throwable) {
            cz.kloron.addons.KloronAddons.LOGGER.warn("Music controls unavailable: {}", e.toString()); null
        }
    }

    enum class Key(val vk: Int) { PREV(0xB1), PLAY(0xB3), NEXT(0xB0) }

    fun press(key: Key) {
        val u = user32 ?: return
        u.keybd_event(key.vk.toByte(), 0, 0, null)
        u.keybd_event(key.vk.toByte(), 0, 2, null) // KEYEVENTF_KEYUP
    }

    // ---- what plays, from the script ---------------------------------------------------------
    private class Song(val title: String, val artist: String, val pos: Long, val end: Long, val at: Long, val playing: Boolean, val vol: Float)
    @Volatile private var song: Song? = null
    @Volatile private var newCover: ByteArray? = null
    @Volatile private var coverFor: String? = null
    private var process: Process? = null
    private var startedAt = 0L
    // the volume just clicked, shown until the script reports it back
    private var volSet = -1f
    private var volSetAt = 0L

    /** Sets the playing app's volume (0..1) in Windows' volume mixer; the game's own volume is not touched. */
    private fun setVolume(v: Float) {
        val out = process?.outputStream ?: return
        volSet = v; volSetAt = System.currentTimeMillis()
        try { out.write("vol ${"%.2f".format(java.util.Locale.ROOT, v)}\n".toByteArray()); out.flush() } catch (_: Exception) {}
    }
    private fun volume(s: Song) = if (System.currentTimeMillis() - volSetAt < 2_000L) volSet else s.vol

    /** Keeps the script running while the option is on (restarted at most every 30 s if it ends), stopped when off. */
    fun tick() {
        val want = Config.musicControls.value && windows
        val p = process
        if (!want) { if (p != null) { p.destroy(); process = null; song = null }; return }
        if (p != null && p.isAlive) return
        val now = System.currentTimeMillis()
        if (now - startedAt < 30_000L) return
        startedAt = now
        try {
            val script = java.nio.file.Files.createTempFile("kloronaddons-media", ".ps1")
            Music::class.java.getResourceAsStream("/assets/kloronaddons/media.ps1")!!.use { java.nio.file.Files.copy(it, script, java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
            script.toFile().deleteOnExit()
            val started = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", script.toString(), ProcessHandle.current().pid().toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
            process = started
            Runtime.getRuntime().addShutdownHook(Thread { started.destroy() })
            Thread({ read(started) }, "KloronAddons music").apply { isDaemon = true }.start()
        } catch (e: Exception) {
            cz.kloron.addons.KloronAddons.LOGGER.warn("Could not start the music reader: {}", e.toString())
        }
    }

    private fun read(p: Process) {
        try {
            p.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                val o = try { JsonParser.parseString(line).asJsonObject } catch (_: Exception) { return@forEachLine }
                val title = o.get("title")?.asString
                if (title.isNullOrEmpty()) { song = null; return@forEachLine }
                val s = Song(title, o.get("artist")?.asString ?: "", o.get("pos")?.asLong ?: 0, o.get("end")?.asLong ?: 0, o.get("at")?.asLong ?: 0, o.get("playing")?.asBoolean == true, o.get("vol")?.asFloat ?: -1f)
                o.get("cover")?.asString?.let { newCover = java.util.Base64.getDecoder().decode(it); coverFor = s.title + "|" + s.artist }
                song = s
            }
        } catch (_: Exception) {}
        if (process === p) song = null
    }

    // ---- cover texture -----------------------------------------------------------------------
    private val COVER = Identifier.fromNamespaceAndPath("kloronaddons", "music_cover")
    private var coverShown: String? = null

    /** Uploads a new cover (render thread); true while the cover matches the song. */
    private fun cover(s: Song): Boolean {
        newCover?.let { bytes ->
            newCover = null
            try {
                val img = com.mojang.blaze3d.platform.NativeImage.read(bytes)
                Minecraft.getInstance().textureManager.register(COVER, net.minecraft.client.renderer.texture.DynamicTexture({ "KloronAddons music cover" }, img))
                coverShown = coverFor
            } catch (e: Exception) { coverShown = null }
        }
        return coverShown == s.title + "|" + s.artist
    }

    // ---- panel -------------------------------------------------------------------------------
    private const val W = 170
    private const val H = 50
    private const val TX = 52
    private const val PAD = 6
    private const val BTN = 12
    private const val BY = 27
    private const val COVER_SIZE = 42
    private const val VBAR = 20
    private const val VX = W - PAD - VBAR
    private fun btnX(i: Int) = TX + (W - PAD - TX) / 2 - (3 * BTN + 2 * 6) / 2 + i * (BTN + 6)

    private fun inInventory() = Minecraft.getInstance().gui.screen() is InventoryScreen

    private fun mmss(ms: Long): String { val s = ms.coerceAtLeast(0) / 1000; return "${s / 60}:${"%02d".format(s % 60)}" }

    private fun fit(text: String, max: Int): String {
        if (Draw.width(text) <= max) return text
        var t = text
        while (t.isNotEmpty() && Draw.width("$t...") > max) t = t.dropLast(1)
        return "$t..."
    }

    /** The panel to draw now (or an example for the HUD editor). */
    fun pieces(sample: Boolean): List<SlayerHud.Piece> {
        if (!sample && !(Config.musicControls.value && windows)) return emptyList()
        val s = if (sample) Song("Song title", "Artist", 75_000, 181_000, System.currentTimeMillis(), false, 0.7f) else song
        if (s == null && !inInventory()) return emptyList()
        val hovered = if (sample) null else hoveredKey()
        return listOf(SlayerHud.Piece(HudLayout.music, W, H) { g -> draw(g, s, hovered, sample) })
    }

    private fun draw(g: GuiGraphicsExtractor, s: Song?, hovered: Key?, sample: Boolean) {
        Theme.useMenu()
        // see-through like the other panels (Panel background, Shift + scroll in the HUD editor)
        val o = HudLayout.music.opacity / 100f * Config.hudOpacity.value / 100f
        Draw.roundBordered(g, 0, 0, W, H, Colors.alpha(Colors.withAlpha(Theme.PANEL, 255), o), Colors.alpha(Theme.SURFACE_BORDER, o))
        val accent = Theme.accent
        if (Config.hudEdge.value && HudLayout.music.edge) g.fill(1, 1, 3, H - 1, accent)
        // cover, or a note when there is none
        if (s != null && !sample && cover(s)) g.blit(RenderPipelines.GUI_TEXTURED, COVER, 4, 4, 0f, 0f, COVER_SIZE, COVER_SIZE, 64, 64, 64, 64)
        else { g.fill(4, 4, 4 + COVER_SIZE, 4 + COVER_SIZE, Colors.withAlpha(Theme.SURFACE_BORDER, 255)); Draw.text(g, "♪", 4 + COVER_SIZE / 2 - Draw.width("♪") / 2, 4 + COVER_SIZE / 2 - 4, Theme.TEXT_DIM) }
        val textW = W - PAD - TX
        if (s == null) { Draw.text(g, "Nothing is playing", TX, 8, Theme.TEXT_DIM) }
        else {
            Draw.text(g, fit(s.title, if (s.vol >= 0) VX - 12 - TX else textW), TX, 6, accent)
            Draw.text(g, fit(s.artist, textW), TX, 16, Theme.TEXT_DIM)
        }
        // buttons: previous, play / pause, next
        for (k in Key.entries) {
            val x = btnX(k.ordinal)
            val c = if (k == hovered) Theme.TEXT else accent
            when (k) {
                Key.PREV -> { g.fill(x + 2, BY + 2, x + 4, BY + 10, c); triangle(g, x + 10, BY + 2, -1, c) }
                Key.NEXT -> { triangle(g, x + 2, BY + 2, 1, c); g.fill(x + 8, BY + 2, x + 10, BY + 10, c) }
                Key.PLAY -> if (s?.playing == true) { g.fill(x + 3, BY + 1, x + 5, BY + 11, c); g.fill(x + 7, BY + 1, x + 9, BY + 11, c) }
                    else triangle(g, x + 3, BY + 1, 1, c, 10)
            }
        }
        // volume of the playing app: speaker and bar
        val vol = if (s == null) -1f else if (sample) s.vol else volume(s)
        if (vol >= 0) {
            val dim = Theme.TEXT_DIM
            // top right, on the title's line
            g.fill(VX - 8, 8, VX - 6, 12, dim)
            triangle(g, VX - 2, 6, -1, dim)
            g.fill(VX, 9, VX + VBAR, 11, Colors.withAlpha(Theme.SURFACE_BORDER, 255))
            val f = (VBAR * vol).toInt()
            g.fill(VX, 9, VX + f, 11, accent)
            g.fill(VX + f - 1, 7, VX + f + 1, 13, accent)
        }
        // progress: time played, bar, length
        if (s != null && s.end > 0) {
            val pos = (if (s.playing && !sample) s.pos + (System.currentTimeMillis() - s.at) else s.pos).coerceIn(0, s.end)
            val left = mmss(pos)
            val right = mmss(s.end)
            small(g, left, TX, 41, Theme.TEXT_DIM)
            val rw = (Draw.width(right) * 0.75f).toInt()
            small(g, right, W - PAD - rw, 41, Theme.TEXT_DIM)
            val bx = TX + (Draw.width(left) * 0.75f).toInt() + 4
            val bw = W - PAD - 4 - rw - bx
            g.fill(bx, 43, bx + bw, 44, Colors.withAlpha(Theme.SURFACE_BORDER, 255))
            val filled = (bw * pos / s.end).toInt()
            g.fill(bx, 43, bx + filled, 44, accent)
            g.fill(bx + filled - 1, 42, bx + filled + 1, 45, accent)
        }
    }

    /** A filled triangle pointing right ([dir] 1) or left (-1), [h] pixels high, built from 1-pixel columns. */
    private fun triangle(g: GuiGraphicsExtractor, x: Int, y: Int, dir: Int, c: Int, h: Int = 8) {
        val w = h / 2
        for (i in 0 until w) {
            val cx = if (dir > 0) x + i else x - i - 1
            g.fill(cx, y + i, cx + 1, y + h - i, c)
        }
    }

    private fun small(g: GuiGraphicsExtractor, text: String, x: Int, y: Int, color: Int) {
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(x.toFloat(), y.toFloat())
        pose.scale(0.75f, 0.75f)
        g.text(Minecraft.getInstance().font, text, 0, 0, color, false)
        pose.popMatrix()
    }

    // ---- clicks (inventory only) ---------------------------------------------------------------
    private fun origin(): Pair<Int, Int> {
        val mc = Minecraft.getInstance()
        return HudLayout.music.origin(W, H, mc.window.guiScaledWidth, mc.window.guiScaledHeight)
    }

    /** The button under ([mx], [my]) in screen coordinates, or null. */
    private fun keyAt(mx: Double, my: Double): Key? {
        val (ox, oy) = origin()
        val lx = (mx - ox) / HudLayout.music.scale
        val ly = (my - oy) / HudLayout.music.scale
        if (ly < BY - 2 || ly > BY + BTN + 2) return null
        return Key.entries.firstOrNull { lx >= btnX(it.ordinal) - 2 && lx < btnX(it.ordinal) + BTN + 2 }
    }

    /** The volume (0..1) a click at ([mx], [my]) on the volume bar picks, or null when it is not on the bar. */
    private fun volumeAt(mx: Double, my: Double): Float? {
        val (ox, oy) = origin()
        val lx = (mx - ox) / HudLayout.music.scale
        val ly = (my - oy) / HudLayout.music.scale
        if (ly < 4 || ly > 16 || lx < VX - 2 || lx > VX + VBAR + 2) return null
        return ((lx - VX) / VBAR).toFloat().coerceIn(0f, 1f)
    }

    private fun hoveredKey(): Key? {
        if (!inInventory()) return null
        val mc = Minecraft.getInstance()
        return keyAt(mc.mouseHandler.getScaledXPos(mc.window), mc.mouseHandler.getScaledYPos(mc.window))
    }

    /** A click in your inventory: true when it hit a button. */
    fun click(mx: Double, my: Double): Boolean {
        if (!Config.musicControls.value || !windows || !inInventory()) return false
        if (song.let { it != null && it.vol >= 0 }) volumeAt(mx, my)?.let { setVolume(it); return true }
        val k = keyAt(mx, my) ?: return false
        press(k)
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
        return true
    }

    /** Where the panel is in your inventory, so overlays like REI keep off it. */
    fun zone(): IntArray? {
        if (!Config.musicControls.value || !windows || !inInventory()) return null
        val (ox, oy) = origin()
        return intArrayOf(ox, oy, (W * HudLayout.music.scale).toInt(), (H * HudLayout.music.scale).toInt())
    }
}
