package cz.kloron.addons.slayer

import cz.kloron.addons.config.Config
import cz.kloron.addons.ui.Access
import cz.kloron.addons.util.Hypixel
import cz.kloron.addons.util.Hypixel.stripFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.particles.ParticleType
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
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
        "Flare Demon", "Kindleheart Demon", "Burningsoul Demon",
    )
    private val chiefNames = listOf("Warrior Wolf", "Ranger Wolf", "Howling Wolf", "Explosive Wolf")

    enum class Attunement(val color: Int) {
        ASHEN(0xFF9A9A9A.toInt()), SPIRIT(0xFFFFFFFF.toInt()), AURIC(0xFFFFFF55.toInt()), CRYSTAL(0xFF55FFFF.toInt()), IMMUNE(0xFFFF5555.toInt());
        val daggers get() = if (this == ASHEN || this == AURIC) fireDaggers else spiritDaggers
    }
    private val fireDaggers = listOf("Firedust Dagger", "Kindlebane Dagger", "Pyrochaos Dagger")
    private val spiritDaggers = listOf("Twilight Dagger", "Mawdredge Dagger", "Deathripper Dagger")
    private val attunementRegex = Regex("\\b(ASHEN|SPIRIT|CRYSTAL|AURIC|IMMUNE)\\b")
    private val pillarRegex = Regex("^(\\d+)s \\d+ hits$")

    /** Entity id -> highlight colour (only entities you can currently see). */
    private val glow = HashMap<Int, Int>()
    /** Entities of other players' slayer bosses that are not drawn. */
    private val hidden = HashSet<Int>()

    var ownBoss: Entity? = null
        private set

    /** Attunement the targeted demon needs right now. */
    var attunement: Attunement? = null
        private set
    /** Seconds until the nearest fire pillar explodes. */
    var pillarSeconds: Int? = null
        private set
    private var lastPillarPing = -1

    /** Last attunement Hypixel announced for each dagger (title shown when you switch it). */
    private val daggerState = HashMap<String, Attunement>()

    // Sven T5: chief entity id -> soul evidence
    private val chiefEvidence = HashMap<Int, Double>()
    var soulChief: Entity? = null
        private set
    var soulChiefName: String? = null
        private set

    private var tick = 0

    fun tick(mc: Minecraft) {
        val level = mc.level ?: return
        val player = mc.player ?: return
        if (++tick % 2 != 0) return
        glow.clear(); hidden.clear()
        ownBoss = null; attunement = null; pillarSeconds = null; soulChief = null; soulChiefName = null
        if (!Config.slayers.value || !Hypixel.inSkyblock) return

        val me = player.gameProfile.name
        val stands = ArrayList<ArmorStand>()
        for (e in level.entitiesForRendering()) if (e is ArmorStand && e.hasCustomName() && e.distanceToSqr(player) < 48.0 * 48.0) stands += e

        val type = Slayer.type
        for (stand in stands) {
            val name = stand.customName?.string?.stripFormatting()?.trim() ?: continue
            if (name.startsWith("Spawned by: ")) {
                val owner = name.removePrefix("Spawned by: ").trim()
                val body = bodyUnder(stand, stands)
                if (owner.equals(me, ignoreCase = true)) {
                    if (body == null) continue
                    ownBoss = body
                    if (Config.slayerHighlightBoss.value && player.hasLineOfSight(body)) glow[body.id] = Config.slayerBossColor.value
                } else if (Config.slayerHideOthers.value) {
                    if (body != null) hidden += body.id
                    for (s in stands) if (near(s, stand, 1.5, 3.5)) hidden += s.id
                }
            } else if (Config.slayerHighlightMiniboss.value && type != null && minibossNames.any { name.contains(it) }) {
                val body = bodyUnder(stand, stands) ?: continue
                if (body.id !in hidden && player.hasLineOfSight(body)) glow[body.id] = Config.slayerMinibossColor.value
            }
        }

        if (type == Slayer.Type.BLAZE) blaze(mc, player, stands)
        if (type == Slayer.Type.WOLF && Slayer.tier >= 5 && Slayer.phase == Slayer.Phase.BOSS) sven(player, stands) else chiefEvidence.clear()
    }

    /** The mob a name tag stand belongs to: the closest living entity right below it. */
    private fun bodyUnder(stand: ArmorStand, stands: List<ArmorStand>): LivingEntity? {
        val level = stand.level()
        val box = stand.boundingBox.inflate(1.5, 0.0, 1.5).expandTowards(0.0, -4.5, 0.0)
        return level.getEntities(stand, box) { it is LivingEntity && it !is ArmorStand && it !is Player && it.isAlive }
            .minByOrNull { it.distanceToSqr(stand) } as LivingEntity?
    }

    private fun near(a: Entity, b: Entity, horizontal: Double, vertical: Double): Boolean {
        val dx = a.x - b.x; val dz = a.z - b.z
        return dx * dx + dz * dz <= horizontal * horizontal && kotlin.math.abs(a.y - b.y) <= vertical
    }

    // ---- Inferno Demonlord ----------------------------------------------------------------------
    private fun blaze(mc: Minecraft, player: Player, stands: List<ArmorStand>) {
        if (Config.blazeAttunement.value) {
            val shields = stands.filter { it.distanceToSqr(player) < 20.0 * 20.0 }.mapNotNull { s ->
                val word = attunementRegex.find(s.customName!!.string.stripFormatting())?.groupValues?.get(1) ?: return@mapNotNull null
                s to Attunement.valueOf(word)
            }
            if (shields.isNotEmpty()) {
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

    /** Hotbar: outline the dagger that matches the needed attunement. */
    @JvmStatic
    fun drawHotbar(g: GuiGraphicsExtractor, stack: ItemStack, x: Int, y: Int) {
        val need = attunement ?: return
        if (need == Attunement.IMMUNE) return
        val dagger = daggerName(stack) ?: return
        if (dagger !in need.daggers) return
        val c = need.color
        val t = Access.outline + 1
        g.fill(x - t, y - t, x + 16 + t, y, c); g.fill(x - t, y + 16, x + 16 + t, y + 16 + t, c)
        g.fill(x - t, y, x, y + 16, c); g.fill(x + 16, y, x + 16 + t, y + 16, c)
    }

    // ---- Sven Packmaster T5 ---------------------------------------------------------------------
    /** Chiefs near the boss; the one surrounded by soul particles is the one to hit. */
    private fun sven(player: Player, stands: List<ArmorStand>) {
        val chiefs = HashMap<Int, Pair<LivingEntity, String>>()
        for (s in stands) {
            val name = s.customName!!.string.stripFormatting()
            val chief = chiefNames.firstOrNull { name.contains(it) } ?: continue
            val body = bodyUnder(s, stands) ?: continue
            chiefs[body.id] = body to chief
        }
        chiefEvidence.keys.retainAll(chiefs.keys)
        for (k in chiefEvidence.keys.toList()) chiefEvidence[k] = chiefEvidence[k]!! * 0.99
        val best = chiefEvidence.filter { it.value >= 2.0 }.maxByOrNull { it.value } ?: return
        val (body, name) = chiefs[best.key] ?: return
        soulChief = body; soulChiefName = name
        if (Config.svenSolver.value) glow[body.id] = Config.slayerSolverColor.value
    }

    // ---- hooks from mixins ----------------------------------------------------------------------
    private val fireParticles: Set<ParticleType<*>> = setOf(
        ParticleTypes.FLAME, ParticleTypes.SMALL_FLAME, ParticleTypes.SOUL_FIRE_FLAME, ParticleTypes.LAVA,
        ParticleTypes.SMOKE, ParticleTypes.LARGE_SMOKE, ParticleTypes.DRIPPING_LAVA, ParticleTypes.FALLING_LAVA, ParticleTypes.LANDING_LAVA,
    )

    /** A particle packet from the server. Returns false when it should not be shown. */
    @JvmStatic
    fun onParticle(type: ParticleType<*>, x: Double, y: Double, z: Double): Boolean {
        if (!Config.slayers.value || !Hypixel.inSkyblock) return true
        if (type == ParticleTypes.SOUL && Slayer.type == Slayer.Type.WOLF && Slayer.tier >= 5) {
            val level = Minecraft.getInstance().level
            // each soul particle counts for the one chief closest to it (within 4 blocks)
            val nearest = level?.let { l ->
                candidateChiefs().mapNotNull { l.getEntity(it) }.filter { it.distanceToSqr(x, y, z) < 16.0 }.minByOrNull { it.distanceToSqr(x, y, z) }
            }
            if (nearest != null) chiefEvidence[nearest.id] = (chiefEvidence[nearest.id] ?: 0.0) + 4.0
        }
        val hide = when (Config.blazeHideFire.value) {
            1 -> Slayer.type == Slayer.Type.BLAZE
            2 -> true
            else -> false
        }
        return !(hide && type in fireParticles)
    }

    /** Living entities below chief name tags (used before any soul particle was seen). */
    private fun candidateChiefs(): List<Int> {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return emptyList()
        val player = mc.player ?: return emptyList()
        val stands = level.entitiesForRendering().filterIsInstance<ArmorStand>()
            .filter { it.hasCustomName() && it.distanceToSqr(player) < 48.0 * 48.0 }
        return stands.filter { s -> chiefNames.any { s.customName!!.string.contains(it) } }.mapNotNull { bodyUnder(it, stands)?.id }
    }

    @JvmStatic
    fun glowColor(entity: Entity): Int = glow[entity.id] ?: -1

    @JvmStatic
    fun isHidden(entity: Entity): Boolean = entity.id in hidden

    /** Chat filter: Hypixel's "wrong attunement" lines. */
    fun allowChat(text: String): Boolean {
        if (!Config.blazeHideDaggerWarnings.value) return true
        val t = text.stripFormatting().trim()
        return t != "Your hit was reduced by Hellion Shield!" && !(t.startsWith("Strike using the ") && t.endsWith(" attunement on your dagger!"))
    }

    fun reset() {
        glow.clear(); hidden.clear(); chiefEvidence.clear(); daggerState.clear()
    }
}
