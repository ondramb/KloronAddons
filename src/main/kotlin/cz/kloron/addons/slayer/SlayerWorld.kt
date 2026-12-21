package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Access
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import net.minecraft.util.Mth
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.particles.ParticleType
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.ChatFormatting
import net.minecraft.world.phys.Vec3
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack

/**
 * Slayer things in the world, all read from entities and name tags the client already has:
 * your boss and minibosses (highlighted only while you can see them), other players' bosses
 * (optionally hidden), the Inferno Demonlord's attunement and fire pillars, and the Sven
 * Packmaster T5 chief that carries the boss's soul. Nothing is clicked or sent for you.
 */
object SlayerWorld {
    private val minibossNames = listOf(
        "Revenant Sycophant", "Revenant Champion", "Deformed Revenant", "Atoned Champion", "Atoned Revenant",
        "Tarantula Vermin", "Tarantula Beast", "Mutant Tarantula", "Primordial Jockey", "Primordial Viscount",
        "Pack Enforcer", "Sven Follower", "Sven Alpha", "Voidling Devotee", "Voidling Radical", "Voidcrazed Maniac",
        "Flare Demon", "Kindleheart Demon", "Burningsoul Demon", "Follower Soul", "Primal Soul",
    )
    /** The Inferno Demonlord's demons; their name tags use circled letters (see [plain]). */
    private val demonNames = listOf("QUAZII", "TYPHOEUS")
    private val demonTypes = setOf(EntityTypes.WITHER_SKELETON, EntityTypes.ZOMBIFIED_PIGLIN)

    /** "ⓆⓊⒶⓏⒾⒾ" -> "QUAZII". */
    private fun plain(s: String) = buildString(s.length) {
        for (c in s) append(when (c) { in 'Ⓐ'..'Ⓩ' -> 'A' + (c - 'Ⓐ'); in 'ⓐ'..'ⓩ' -> 'a' + (c - 'ⓐ'); else -> c })
    }

    private val chiefNames = listOf("Warrior Wolf", "Ranger Wolf", "Howling Wolf", "Explosive Wolf")
    private val bossNames = listOf(
        "Revenant Horror", "Atoned Horror", "Tarantula Broodfather", "Conjoined Brood", "Sven Packmaster", "Packmaster Soul",
        "Voidgloom Seraph", "Inferno Demonlord", "Riftstalker Bloodfiend", "Bloodfiend",
    )
    /** Owner tag above a slayer mob: "Spawned by: Name" (older) or "Name's SLAYER BOSS" (also on the Sven T5 chiefs). */
    private val ownerRegex = Regex("""(?:Spawned by: ([A-Za-z0-9_]{1,16})|([A-Za-z0-9_]{1,16})['\u2019]s SLAYER BOSS)""")

    enum class Attunement(val color: Int) {
        ASHEN(0xFF9A9A9A.toInt()), SPIRIT(0xFFFFFFFF.toInt()), AURIC(0xFFFFFF55.toInt()), CRYSTAL(0xFF55FFFF.toInt()), IMMUNE(0xFFFF5555.toInt());
        val daggers get() = if (this == ASHEN || this == AURIC) fireDaggers else spiritDaggers
    }
    private val fireDaggers = listOf("Firedust Dagger", "Kindlebane Dagger", "Pyrochaos Dagger")
    private val spiritDaggers = listOf("Twilight Dagger", "Mawdredge Dagger", "Deathripper Dagger")
    private val attunementRegex = Regex("\\b(ASHEN|SPIRIT|CRYSTAL|AURIC|IMMUNE)\\b")
    /** "ASHEN ♨6 04:01": the hits the shield still takes. */
    private val hitsRegex = Regex("\\b(?:ASHEN|SPIRIT|CRYSTAL|AURIC)\\s*[^\\d\\s]?\\s*(\\d+)\\b(?!:)")
    private val pillarRegex = Regex("^(\\d+)s \\d+ hits$")

    /** Entity id -> highlight colour (only entities you can currently see). */
    private val glow = HashMap<Int, Int>()
    /** Entities of other players' slayer bosses that are not drawn. */
    private val hidden = HashSet<Int>()

    var ownBoss: Entity? = null
        private set
    private var lastBossId = -1
    /** When your boss's body (a new one) first showed up in the world. */
    var bossSeenAt = 0L
        private set
    private var seenBossId = -1

    /** Attunement the targeted demon needs right now. */
    var attunement: Attunement? = null
        private set
    /** Seconds until the nearest fire pillar explodes. */
    var pillarSeconds: Int? = null
        private set
    private var lastPillarPing = -1

    /** Last attunement Hypixel announced for each dagger (title shown when you switch it). */
    private val daggerState = HashMap<String, Attunement>()

    var soulChief: Entity? = null
        private set
    /** What the line from the crosshair leads to (your boss, or the Sven chief to hit) and its colour; only while nothing blocks the view to it. */
    private var lineTarget: Entity? = null
    private var lineColor = 0
    var soulChiefName: String? = null
        private set

    /** Boxes drawn this tick (they are depth tested, so walls hide them). */
    private class Mark(val entity: Entity, val color: Int)
    private val marks = ArrayList<Mark>()

    /** Highlights [e] in the chosen style: the outline only while you can see it, the box like any block would be hidden. */
    private fun mark(e: Entity, color: Int, player: Player?) {
        if (marks.any { it.entity === e } || e.id in glow) return
        val style = Config.slayerHighlightStyle.value
        if (style != 1 && player != null && player.hasLineOfSight(e)) glow[e.id] = color
        if (style != 0) marks += Mark(e, color)
    }

    private fun drawMarks() {
        if (marks.isEmpty()) return
        val width = Config.slayerBoxWidth.value.toFloat()
        val fillAlpha = (Config.slayerBoxFill.value * 255 / 100).coerceIn(0, 255)
        for (m in marks) {
            val rgb = m.color and 0xFFFFFF
            val fill = (fillAlpha shl 24) or rgb
            val style = if (fillAlpha > 0) GizmoStyle.strokeAndFill(0xFF000000.toInt() or rgb, width, fill) else GizmoStyle.stroke(0xFF000000.toInt() or rgb, width)
            Gizmos.cuboid(m.entity.boundingBox.inflate(0.08), style)
        }
    }

    fun tick(mc: Minecraft) {
        val level = mc.level ?: return
        val player = mc.player ?: return
        glow.clear(); hidden.clear(); marks.clear()
        ownBoss = null; owned.clear(); attunement = null; attunementLabels = emptyList(); pillarSeconds = null; demonHurt = false; soulChief = null; soulChiefName = null; lineTarget = null
        if (!Config.slayers.value || !Hypixel.inSkyblock) { svenReset(); return }

        val me = player.gameProfile.name
        val stands = ArrayList<ArmorStand>()
        for (e in level.entitiesForRendering()) if (e is ArmorStand && e.hasCustomName() && e.distanceToSqr(player) < 48.0 * 48.0) stands += e

        val type = Slayer.type
        val names = HashMap<Int, String>(stands.size)
        for (s in stands) names[s.id] = s.customName!!.string.stripFormatting().trim()
        foreignChiefTags.clear()
        ownerTags.clear()
        labels = stands.filter { s -> names[s.id]!!.let { n -> mobLabel.containsMatchIn(n) || bossNames.any { n.contains(it) } || chiefNames.any { n.contains(it) } || minibossNames.any { n.contains(it) } } }
        for (stand in stands) {
            val name = names[stand.id] ?: continue
            val ownerMatch = ownerRegex.find(name)
            if (ownerMatch != null) {
                val owner = ownerMatch.groupValues[1].ifEmpty { ownerMatch.groupValues[2] }
                val mine = owner.equals(me, ignoreCase = true)
                ownerTags += stand to mine
                // what this tag belongs to: the closest name tag next to it that names a boss, chief or miniboss
                val label = stands.filter { it !== stand && near(it, stand, 1.0, 1.5) }
                    .mapNotNull { s -> names[s.id]?.let { n -> s to n } }
                    .filter { (_, n) -> bossNames.any { n.contains(it) } || chiefNames.any { n.contains(it) } || minibossNames.any { n.contains(it) } }
                    .minByOrNull { it.first.distanceToSqr(stand) }
                val chief = label != null && chiefNames.any { label.second.contains(it) } && bossNames.none { label.second.contains(it) }
                val miniboss = label != null && !chief && bossNames.none { label.second.contains(it) }
                if (chief) {
                    if (!mine) {
                        foreignChiefTags += label!!.first.id
                        if (Config.slayerHideOthers.value) hideCluster(stand, stands)
                    }
                    continue
                }
                if (miniboss) continue
                // in the split phase your owner tag stands over a demon: take the demon, never a normal blaze next to it
                val demonTag = if (type == Slayer.Type.BLAZE) stands.firstOrNull { it !== stand && near(it, stand, 1.0, 1.5) && plain(names[it.id]!!).uppercase().let { n -> demonNames.any { n.contains(it) } } } else null
                if (demonTag != null) {
                    val demon = bodyUnder(stand, stands, want = demonTypes) ?: continue
                    if (mine) {
                        owned += demon
                        // "6.6M/10M": it already took a hit, so it can be hit (often before it reports landing)
                        demonHpRegex.find(names[demonTag.id]!!)?.let { if (it.groupValues[1] != it.groupValues[2]) demonHurt = true }
                        if (Config.slayerHighlightBoss.value && !demon.isInvisible) mark(demon, bossColor(), player)
                    }
                    else if (Config.slayerHideOthers.value) { hidden += demon.id; hideCluster(stand, stands) }
                    continue
                }
                // the mob right under the boss's own name tag (not a miniboss or chief that has its own tag);
                // when that can't be told this tick, keep the boss we already found
                val chiefIds = chiefs.values.mapTo(HashSet()) { it.entity.id }
                val body = label?.let { bodyFor(it.first, chiefIds) }
                    ?: (if (mine) (level.getEntity(lastBossId) as? LivingEntity)?.takeIf { it.isAlive && near(it, stand, 6.0, 6.0) } else null)
                    ?: bodyUnder(label?.first ?: stand, stands, exclude = chiefIds)
                if (mine) {
                    lastBossId = body?.id ?: lastBossId
                    if (body == null) continue
                    if (body.id != seenBossId) { seenBossId = body.id; bossSeenAt = System.currentTimeMillis(); Slayer.onBossSeen(bossSeenAt) }
                    ownBoss = body
                    owned += body
                    if (body.isAlive) Slayer.onBossVisible()
                    if (Config.slayerHighlightBoss.value && !body.isInvisible) mark(body, bossColor(), player)
                } else if (Config.slayerHideOthers.value) {
                    if (body != null) hidden += body.id
                    hideCluster(stand, stands)
                }
            } else if (Config.slayerHighlightMiniboss.value && type != null && minibossNames.any { name.contains(it) }) {
                val body = bodyFor(stand) ?: bodyUnder(stand, stands) ?: continue
                if (body.id !in hidden) mark(body, cz.kloron.addons.ui.Colors.live(Config.slayerMinibossColor.value), player)
            }
        }

        if (type == Slayer.Type.BLAZE) {
            demonTarget()
            blaze(mc, player, stands)
            // the attunement is only known now: repaint the boss marked above in its colour
            ownBoss?.let { b ->
                val c = bossColor()
                if (b.id in glow) glow[b.id] = c
                marks.replaceAll { if (it.entity === b) Mark(b, c) else it }
            }
        }
        if (type == Slayer.Type.WOLF && Slayer.tier >= 5 && Slayer.phase == Slayer.Phase.BOSS) {
            // the boss's name tag can vanish while its soul is in a chief: keep using the boss we found
            val boss = ownBoss ?: level.getEntity(lastBossId)?.takeIf { it.isAlive && it.distanceToSqr(player) < 48.0 * 48.0 }
            sven(boss, stands)
        } else svenReset()
        lineTarget(player)
        drawMarks()
    }

    private fun lineTarget(player: Player) {
        if (!Config.slayerLine.value) return
        val (target, color) = when {
            possessing && soulChief != null && Config.svenSolver.value -> soulChief!! to cz.kloron.addons.ui.Colors.live(Config.slayerSolverColor.value)
            possessing -> return
            else -> (ownBoss?.takeIf { !it.isInvisible } ?: return) to bossColor()
        }
        // never through walls: only while you could see it by turning to it
        if (target.distanceToSqr(player) > 40.0 * 40.0 || !player.hasLineOfSight(target)) return
        lineTarget = target; lineColor = color
    }

    /** Your boss and its demons with the attunement each needs, shown on their bodies. */
    private class AttunementLabel(val body: LivingEntity, val att: Attunement, val hits: String?)
    private var attunementLabels: List<AttunementLabel> = emptyList()

    /**
     * HUD, every frame: the attunement word at half each body's height, only while you can see that body
     * (never through walls). Drawn as HUD so the boss's outline and box can't cover it.
     */
    fun drawAttunementLabels(g: GuiGraphicsExtractor, partialTick: Float) {
        val mc = Minecraft.getInstance()
        if (attunementLabels.isEmpty() || mc.gui.hud.isHidden) return
        val player = mc.player ?: return
        val camera = mc.gameRenderer.mainCamera()
        val f = camera.forwardVector()
        val font = mc.font
        val h = g.guiHeight()
        for (label in attunementLabels) {
            val e = label.body; val a = label.att; val hits = label.hits
            if (e.isRemoved || e.isInvisible || e.distanceToSqr(player) > 40.0 * 40.0 || !player.hasLineOfSight(e)) continue
            val at = Vec3(Mth.lerp(partialTick.toDouble(), e.xo, e.x), Mth.lerp(partialTick.toDouble(), e.yo, e.y) + e.bbHeight * 0.5, Mth.lerp(partialTick.toDouble(), e.zo, e.z))
            val rel = at.subtract(camera.position())
            val dist = rel.length()
            if (rel.x * f.x() + rel.y * f.y() + rel.z * f.z() <= 0.5) continue // behind you
            val ndc = mc.gameRenderer.projectPointToScreen(at)
            val sx = ((ndc.x + 1) / 2 * g.guiWidth()).toFloat()
            val sy = ((1 - ndc.y) / 2 * h).toFloat()
            // about the size it would have in the world, but always readable
            val k = (0.035 * h / dist).toFloat().coerceIn(1f, 3f)
            val text = Component.literal(a.name + if (hits != null) " $hits ${if (hits == "1") "hit" else "hits"}" else "").withStyle(ChatFormatting.BOLD)
            val pose = g.pose()
            pose.pushMatrix()
            pose.translate(sx, sy)
            pose.scale(k, k)
            val x = -font.width(text) / 2; val y = -4
            g.text(font, text, x, y, a.color, false)
            pose.popMatrix()
        }
    }

    /** Every frame: a line from the crosshair to [lineTarget], so you see where to turn. */
    fun drawLine(camera: Camera, partialTick: Float) {
        val e = lineTarget ?: return
        if (e.isRemoved) return
        val f = camera.forwardVector()
        val from = camera.position().add(f.x() * 0.5, f.y() * 0.5, f.z() * 0.5)
        val to = Vec3(Mth.lerp(partialTick.toDouble(), e.xo, e.x), Mth.lerp(partialTick.toDouble(), e.yo, e.y) + e.bbHeight / 2.0, Mth.lerp(partialTick.toDouble(), e.zo, e.z))
        Gizmos.line(from, to, 0xFF000000.toInt() or (lineColor and 0xFFFFFF), Config.slayerLineWidth.value.toFloat())
    }

    /** Every owner tag ("<name>'s SLAYER BOSS") this tick and whether it is yours. */
    private val ownerTags = ArrayList<Pair<ArmorStand, Boolean>>()

    /** True when the owner tag closest to [e] is yours (so it belongs to your boss, not someone else's). */
    private fun ownedByMe(e: Entity): Boolean {
        val nearest = ownerTags.minByOrNull { it.first.distanceToSqr(e) } ?: return false
        return nearest.second && nearest.first.distanceToSqr(e) < 16.0 * 16.0
    }

    /** Chief name tags that belong to another player's Sven (they carry that player's owner tag). */
    private val foreignChiefTags = HashSet<Int>()

    /** Hides another player's slayer mob: its body and the name tags around it. */
    private fun hideCluster(stand: ArmorStand, stands: List<ArmorStand>) {
        bodyUnder(stand, stands)?.let { hidden += it.id }
        for (s in stands) if (near(s, stand, 1.5, 3.5)) hidden += s.id
    }

    /** Mob name tags this tick ("[Lv512] Packmaster Soul 60M/60M", chiefs, minibosses, ...): each mob has one right above it. */
    private var labels: List<ArmorStand> = emptyList()
    private val mobLabel = Regex("""\[Lv\d+]""")

    private fun horizontalSq(a: Entity, b: Entity): Double { val dx = a.x - b.x; val dz = a.z - b.z; return dx * dx + dz * dz }

    /**
     * The mob this name tag sits on: a mob of the slayer's type right below it whose closest name tag is
     * this one. A miniboss or another chief standing next to it has its own tag closer, so it is never
     * taken by mistake, however crowded it gets.
     */
    private fun bodyFor(label: ArmorStand, exclude: Set<Int> = emptySet()): LivingEntity? {
        val want = when (Slayer.type) {
            Slayer.Type.WOLF -> EntityTypes.WOLF
            Slayer.Type.ZOMBIE -> EntityTypes.ZOMBIE
            Slayer.Type.ENDERMAN -> EntityTypes.ENDERMAN
            Slayer.Type.BLAZE -> EntityTypes.BLAZE
            else -> return null
        }
        val box = label.boundingBox.inflate(1.2, 0.0, 1.2).expandTowards(0.0, -4.5, 0.0)
        return label.level().getEntities(label, box) { it.type == want && it is LivingEntity && it.isAlive && it.id !in exclude }
            .filter { body ->
                labels.filter { it.y >= body.y && it.y - body.y <= 4.5 }.minByOrNull { horizontalSq(it, body) } === label
            }
            .minByOrNull { horizontalSq(it, label) } as LivingEntity?
    }

    /** The mob a name tag stand belongs to: the closest living entity right below it, preferring the slayer's mob type. */
    private fun bodyUnder(stand: ArmorStand, stands: List<ArmorStand>, exclude: Set<Int> = emptySet(), want: Set<EntityType<*>>? = null): LivingEntity? {
        val level = stand.level()
        val box = stand.boundingBox.inflate(1.5, 0.0, 1.5).expandTowards(0.0, -4.5, 0.0)
        val types = want ?: when (Slayer.type) {
            Slayer.Type.WOLF -> setOf(EntityTypes.WOLF)
            Slayer.Type.ZOMBIE -> setOf(EntityTypes.ZOMBIE)
            Slayer.Type.ENDERMAN -> setOf(EntityTypes.ENDERMAN)
            Slayer.Type.BLAZE -> setOf(EntityTypes.BLAZE)
            else -> null
        }
        return level.getEntities(stand, box) { it is LivingEntity && it !is ArmorStand && it !is Player && it.isAlive && it.id !in exclude }
            .minByOrNull { it.distanceToSqr(stand) + if (types != null && it.type !in types) 1000.0 else 0.0 } as LivingEntity?
    }

    private fun near(a: Entity, b: Entity, horizontal: Double, vertical: Double): Boolean {
        val dx = a.x - b.x; val dz = a.z - b.z
        return dx * dx + dz * dz <= horizontal * horizontal && kotlin.math.abs(a.y - b.y) <= vertical
    }

    // ---- Inferno Demonlord ----------------------------------------------------------------------
    /** Every mob with your owner tag this tick (the Demonlord and its demons). */
    private val owned = ArrayList<LivingEntity>()
    private var splits = 0
    private var demonsUp = false
    private var splitsOf = 0L
    private var demonsAt = 0L
    private var demonsLanded = true
    private var demonHurt = false
    private val demonHpRegex = Regex("([\\d.,]+[kMB]?)/([\\d.,]+[kMB]?)")
    /** How long the demons fly before they land and can be hit; measured in each split (clips: 2.15 to 2.5 s). */
    private var demonFallMs = 2_300L
    /** Seconds until the demons land, while they are still in the air. */
    val demonSeconds: Double?
        get() = if (demonsLanded || !Config.blazeDemonTimer.value) null
            else (demonFallMs - (System.currentTimeMillis() - demonsAt)).coerceAtLeast(0L) / 1000.0

    /**
     * Inferno Demonlord split into its demons: only one can be hit at a time. The first split starts with
     * the wither skeleton (Quazii), the second with the pigman (Typhoeus); when one dies the other is next.
     */
    private fun demonTarget() {
        if (splitsOf != Slayer.bossSpawn) { splitsOf = Slayer.bossSpawn; splits = 0; demonsUp = false }
        val skeleton = owned.firstOrNull { it.type == EntityTypes.WITHER_SKELETON }
        val pigman = owned.firstOrNull { it.type == EntityTypes.ZOMBIFIED_PIGLIN }
        val up = skeleton != null || pigman != null
        val now = System.currentTimeMillis()
        if (up && !demonsUp) { splits++; demonsAt = now; demonsLanded = false }
        demonsUp = up
        if (!up) { demonsLanded = true; return }
        // they spawn high up and are immune until they land: the first hit that lands or the ground, whichever we see first
        val grounded = now - demonsAt > 300L && (skeleton?.onGround() == true || pigman?.onGround() == true)
        if (!demonsLanded && (demonHurt || grounded || now - demonsAt > 10_000L)) {
            demonsLanded = true
            // a hit that landed proves they could be hit by then (keep the shortest); the ground is reported
            // late: they can be hit about 0.35 s before it (players saw the timer that much late)
            // shortcut: fixed 350 ms correction, measure it again if the timer is reported off
            // the server's timing varies from split to split: move halfway to each new measurement, up or down
            val fall = if (demonHurt) now - demonsAt else if (grounded) now - demonsAt - 350L else null
            // a split seen late (demons loaded far away) or a very late first hit is no measurement
            fall?.takeIf { it in 1_500L..3_500L }?.let { demonFallMs = (demonFallMs + it) / 2 }
        }
        ownBoss = if (skeleton != null && pigman != null) (if (splits % 2 == 1) skeleton else pigman) else skeleton ?: pigman
    }

    private fun blaze(mc: Minecraft, player: Player, stands: List<ArmorStand>) {
        if ((Config.blazeAttunement.value || Config.blazeAttunementLabel.value) && Slayer.phase == Slayer.Phase.BOSS) {
            // only shields of your own boss and its demons: each belongs to the owner tag closest to it
            val shields = stands.filter { it.distanceToSqr(player) < 20.0 * 20.0 && ownedByMe(it) }.mapNotNull { s ->
                val word = attunementRegex.find(s.customName!!.string.stripFormatting())?.groupValues?.get(1) ?: return@mapNotNull null
                s to Attunement.valueOf(word)
            }
            // each body gets the shield tag right above it
            if (Config.blazeAttunementLabel.value) attunementLabels = owned.mapNotNull { b ->
                shields.filter { it.first.y >= b.y && horizontalSq(it.first, b) < 2.0 * 2.0 }.minByOrNull { horizontalSq(it.first, b) }?.let { (tag, a) ->
                    val hits = hitsRegex.find(tag.customName!!.string.stripFormatting())?.groupValues?.get(1)
                    AttunementLabel(b, a, hits)
                }
            }
            if (Config.blazeAttunement.value && shields.isNotEmpty()) {
                // the demon you aim at, else the one next to your boss, else the nearest
                val target = mc.crosshairPickEntity
                val pick = target?.let { t -> shields.minByOrNull { it.first.distanceToSqr(t) }?.takeIf { it.first.distanceToSqr(t) < 9.0 } }
                    ?: ownBoss?.let { b -> shields.minByOrNull { it.first.distanceToSqr(b) } }
                    ?: shields.minByOrNull { it.first.distanceToSqr(player) }
                attunement = pick?.second
            }
        }
        if (Config.blazePillars.value) {
            val seconds = stands.filter { it.distanceToSqr(player) < 24.0 * 24.0 }.mapNotNull {
                pillarRegex.matchEntire(it.customName!!.string.stripFormatting().trim())?.groupValues?.get(1)?.toIntOrNull()
            }.minOrNull()
            pillarSeconds = seconds
            if (seconds != null && seconds <= 3 && seconds != lastPillarPing && Config.slayerSounds.value) {
                lastPillarPing = seconds
                Slayer.playPing(2f - seconds * 0.25f)
            }
            if (seconds == null) lastPillarPing = -1
        }
    }

    /** Inferno Demonlord: the boss takes the colour of the attunement it needs, so you see which dagger to hit with. */
    private fun bossColor() = attunement?.takeIf { Slayer.type == Slayer.Type.BLAZE && Slayer.phase == Slayer.Phase.BOSS }?.color
        ?: cz.kloron.addons.ui.Colors.live(Config.slayerBossColor.value)

    /** Hypixel shows the new attunement as a title when you switch a dagger. */
    @JvmStatic
    fun onTitle(title: Component) {
        val word = attunementRegex.find(title.string.stripFormatting())?.groupValues?.get(1) ?: return
        val held = Minecraft.getInstance().player?.mainHandItem ?: return
        val dagger = daggerName(held) ?: return
        daggerState[dagger] = Attunement.valueOf(word)
    }

    private fun daggerName(stack: ItemStack): String? {
        if (stack.isEmpty) return null
        val name = stack.hoverName.string
        return (fireDaggers + spiritDaggers).firstOrNull { name.contains(it) }
    }

    /** Hint under the crosshair: which dagger and whether to switch it. */
    fun daggerHint(): String? {
        val need = attunement ?: return null
        if (need == Attunement.IMMUNE) return "Immune - wait"
        val player = Minecraft.getInstance().player ?: return null
        val inv = player.inventory
        val dagger = (0..8).mapNotNull { daggerName(inv.getItem(it)) }.firstOrNull { it in need.daggers } ?: return null
        val state = daggerState[dagger]
        return when {
            state == null -> dagger
            state == need -> "$dagger - ready"
            else -> "$dagger - switch to ${need.name.lowercase().replaceFirstChar { it.uppercase() }}"
        }
    }

    // ---- Sven Packmaster T5 ---------------------------------------------------------------------
    // Mid-fight the boss turns invisible and its soul goes into one of the four chief wolves next to it.
    // Evidence for each chief: being right next to the boss just before it vanishes, then the SOUL
    // particles the server sends around the possessed chief. A chief at 1 HP is stunned and is not it.
    private class Chief(var entity: LivingEntity, val name: String) {
        var evidence = 0.0
        val stunned get() = entity.health <= 1f
        val gone get() = entity.isRemoved || !entity.isAlive
    }
    /** The chiefs by name ("Warrior Wolf", ...); which wolf each one is gets checked again every tick. */
    private val chiefs = HashMap<String, Chief>()
    private var possessed: Chief? = null
    /** The boss is invisible: its soul is in a chief. */
    var possessing = false
        private set

    private fun sven(boss: Entity?, stands: List<ArmorStand>) {
        if (boss == null) { possessed = null; return }
        chiefs.values.removeIf { it.gone }
        for (s in stands) {
            val name = s.customName!!.string.stripFormatting()
            val chief = chiefNames.firstOrNull { name.contains(it) } ?: continue
            if (s.id in foreignChiefTags || s.distanceToSqr(boss) > 24.0 * 24.0) continue
            val body = bodyFor(s, setOf(boss.id)) ?: continue
            val known = chiefs[chief]
            when {
                known == null -> chiefs[chief] = Chief(body, chief)
                known.entity !== body -> { known.entity = body; known.evidence = 0.0 } // it was the wrong wolf
            }
        }

        val now = boss.isInvisible
        if (now != possessing) { possessing = now; possessed = null }
        if (possessing) {
            for (c in chiefs.values) c.evidence *= 0.9
            // the invisible boss stays with the chief it possessed: credit the one chief right next to it
            chiefs.values.filter { !it.stunned }
                .map { it to (it.entity.x - boss.x).let { dx -> dx * dx } + (it.entity.z - boss.z).let { dz -> dz * dz } }
                .filter { it.second <= 2.25 }
                .minByOrNull { it.second }
                ?.let { it.first.evidence += 1.5 }
            val current = possessed?.takeIf { !it.gone && !it.stunned }
            val best = chiefs.values.filter { !it.stunned && it.evidence > 3.0 }.maxByOrNull { it.evidence }
            possessed = when {
                best == null -> current
                current == null -> best
                best !== current && best.evidence >= current.evidence + 2.0 -> best
                else -> current
            }
        } else {
            // while the boss is out, no chief has its soul
            for (c in chiefs.values) c.evidence = 0.0
        }

        val chief = possessed ?: return
        soulChief = chief.entity; soulChiefName = chief.name
        if (Config.svenSolver.value) mark(chief.entity, cz.kloron.addons.ui.Colors.live(Config.slayerSolverColor.value), player = Minecraft.getInstance().player)
    }

    private fun svenReset() {
        chiefs.clear(); possessed = null; possessing = false
    }

    // ---- hooks from mixins ----------------------------------------------------------------------
    // attunement colours also come as spell sparkles (the small coloured crosses)
    private val dustParticles: Set<ParticleType<*>> = setOf(
        ParticleTypes.DUST, ParticleTypes.DUST_COLOR_TRANSITION,
        ParticleTypes.ENTITY_EFFECT, ParticleTypes.EFFECT, ParticleTypes.INSTANT_EFFECT, ParticleTypes.WITCH,
    )
    private val fireParticles: Set<ParticleType<*>> = setOf(
        ParticleTypes.FLAME, ParticleTypes.SMALL_FLAME, ParticleTypes.SOUL_FIRE_FLAME, ParticleTypes.LAVA,
        ParticleTypes.SMOKE, ParticleTypes.LARGE_SMOKE, ParticleTypes.DRIPPING_LAVA, ParticleTypes.FALLING_LAVA, ParticleTypes.LANDING_LAVA,
        ParticleTypes.WHITE_SMOKE, ParticleTypes.CAMPFIRE_COSY_SMOKE, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, ParticleTypes.ASH, ParticleTypes.WHITE_ASH,
        ParticleTypes.DRIPPING_DRIPSTONE_LAVA, ParticleTypes.FALLING_DRIPSTONE_LAVA,
    )
    /** Made by the game itself: blaze and fireball smoke, lava pops and drips, nether ash. Not flames, so torches keep theirs. */
    private val ownFireParticles: Set<ParticleType<*>> = fireParticles - setOf(ParticleTypes.FLAME, ParticleTypes.SMALL_FLAME, ParticleTypes.SOUL_FIRE_FLAME)

    /** A particle packet from the server. Returns false when it should not be shown. */
    @JvmStatic
    fun onParticle(type: ParticleType<*>, x: Double, y: Double, z: Double, count: Int): Boolean {
        if (!Config.slayers.value || !Hypixel.inSkyblock) return true
        // the possessed chief's soul shows as packets of exactly 2 SOUL particles; other soul effects use other counts
        if (type == ParticleTypes.SOUL && count == 2 && possessing) {
            // each such packet counts for the one chief it is closest to (within 2 blocks of its body)
            val nearest = chiefs.values.filter { !it.stunned && !it.gone }
                .map { it to it.entity.distanceToSqr(x, y - 0.5, z) }
                .filter { it.second <= 4.0 }
                .minByOrNull { it.second }
            // not when another mob (a miniboss, a grinding mob) is closer to the particles than that chief
            if (nearest != null) {
                val level = nearest.first.entity.level()
                val chiefIds = chiefs.values.mapTo(HashSet()) { it.entity.id }
                val closerWolf = level.getEntities(nearest.first.entity, nearest.first.entity.boundingBox.inflate(2.5)) {
                    it is LivingEntity && it !is ArmorStand && it !is Player && it.id !in chiefIds && it.id != lastBossId && it.isAlive
                }.any { it.distanceToSqr(x, y - 0.5, z) < nearest.second }
                if (!closerWolf) nearest.first.evidence += 4.0
            }
        }
        return !(hideFire() && type in fireParticles)
    }

    private fun hideFire() = Config.slayers.value && Hypixel.inSkyblock && when (Config.blazeHideFire.value) {
        1 -> Slayer.type == Slayer.Type.BLAZE
        2 -> true
        else -> false
    }

    /**
     * Every particle, also the ones the game makes itself: the thick smoke blazes give off (torches
     * don't use it) and, only in Blaze quests, the coloured attunement dust (elsewhere dust means other things).
     */
    @JvmStatic
    fun keepParticle(type: ParticleType<*>): Boolean =
        !(hideFire() && (type in ownFireParticles || (Slayer.type == Slayer.Type.BLAZE && type in dustParticles)))

    @JvmStatic
    fun glowColor(entity: Entity): Int = glow[entity.id] ?: -1

    @JvmStatic
    fun isHidden(entity: Entity): Boolean =
        entity.id in hidden || (entity is net.minecraft.world.entity.projectile.hurtingprojectile.Fireball && hideFire())

    /** Chat filter: Hypixel's "wrong attunement" lines. */
    fun allowChat(text: String): Boolean {
        if (!Config.blazeHideDaggerWarnings.value) return true
        val t = text.stripFormatting().trim()
        return t != "Your hit was reduced by Hellion Shield!" && !(t.startsWith("Strike using the ") && t.endsWith(" attunement on your dagger!"))
    }

    fun reset() {
        glow.clear(); hidden.clear(); marks.clear(); daggerState.clear(); svenReset(); lastBossId = -1
    }
}
