package cz.kloron.addons.replay

import cz.kloron.addons.KloronAddons
import cz.kloron.addons.config.Config
import cz.kloron.addons.slayer.Slayer
import cz.kloron.addons.slayer.SlayerWorld
import cz.kloron.addons.util.Hypixel.stripFormatting
import cz.kloron.addons.util.Msg
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.Gizmos
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.Mth
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import java.util.concurrent.CompletableFuture

/**
 * 3D replay of your slayer bosses. Every tick keeps the pose of each mob and player around you, and once the
 * blocks they stand on; the player draws both again far above the live world, so it works anywhere and shows
 * nothing of what is live. It opens only after the fight. Files stay on your PC, nothing is sent.
 */
object Replay {
    enum class View(val label: String) { FREE("Free"), EYES("Your eyes"), BOSS("Boss") }

    private const val RADIUS = 32.0
    /** Longer fights keep their last minute. */
    private const val MAX_FRAMES = 60 * 20
    /** After the kill, so the drops are on it. */
    private const val TAIL = 3 * 20
    /** How high the stage is: past anything the live world draws. */
    private const val HIGH = 20_000.0

    private var clip: Clip? = null
    private var level: Any? = null
    private var tail = 0
    private var slain = false
    private var health = 1f
    private var pillar = false
    private val looks = HashMap<Int, Look>()
    /** What recording took, in nanoseconds: all ticks together and the longest one. */
    var spent = 0L; var worst = 0L; var ticks = 0

    fun init() {
        LevelRenderEvents.COLLECT_SUBMITS.register { ctx ->
            val s = playing ?: return@register
            val camera = ctx.levelState().cameraRenderState
            s.clip.arena.submit(ctx.submitNodeCollector(), ctx.poseStack(), camera, camera.cullFrustum, s.clip.base, s.stage)
        }
    }

    // ---- recording ---------------------------------------------------------------------------------
    fun tick(mc: Minecraft) {
        val player = mc.player; val now = mc.level
        if (!Config.slayerReplay.value || player == null || now == null) { clip = null; return }
        if (level !== now) { clip = null; level = now }
        val fighting = Slayer.phase == Slayer.Phase.BOSS
        clip?.let { c ->
            if (fighting && tail > 0) finish(c) // the next boss is already up
            else if (!fighting) {
                if (tail == 0) { tail = TAIL; slain = Slayer.phase == Slayer.Phase.SLAIN; event(c, if (slain) "Kill" else "End", if (slain) "Boss slain" else "The fight ended") }
                else if (--tail == 0) finish(c)
            }
        }
        if (clip == null) {
            if (!fighting) return
            val at = player.blockPosition()
            clip = Clip(Slayer.sessionKey ?: "Slayer boss", player.id, BlockPos(at.x and -16, at.y and -16, at.z and -16), Arena(now.dimensionType().cardinalLightType() == net.minecraft.world.level.CardinalLighting.Type.NETHER)).also { event(it, "Boss", "Boss spawned") }
            health = player.health; pillar = false; tail = 0; looks.clear()
        }
        record(mc, clip ?: return)
    }

    private fun record(mc: Minecraft, c: Clip) {
        val start = System.nanoTime()
        val player = mc.player!!; val origin = c.base
        val shots = ArrayList<Shot>()
        for (e in mc.level!!.entitiesForRendering()) {
            if (e.distanceToSqr(player) > RADIUS * RADIUS || SlayerWorld.isHidden(e)) continue
            val state = mc.entityRenderDispatcher.extractEntity(e, 1f); val pose = Pose.of(state.javaClass)
            val look = Look.of(e, looks[e.id]); looks[e.id] = look
            shots += Shot(e.id, look, state.nameTag, pose.layout, pose.read(state, origin))
        }
        c.arena.grow(mc, player.blockPosition())
        SlayerWorld.ownBoss?.let { c.boss = it.id }
        val lost = health - player.health
        if (lost > player.maxHealth * 0.1f) event(c, "Hit", "You lost ${(lost / player.maxHealth * 100).toInt()}% of your health")
        health = player.health
        val burning = SlayerWorld.pillarSeconds != null
        if (burning && !pillar) event(c, "Pillar", "Fire pillar")
        pillar = burning
        c.frames += Clip.Frame(shots, player.yRot, player.xRot, player.eyeHeight, SlayerWorld.attunement?.color ?: 0)
        if (c.frames.size > MAX_FRAMES) {
            c.frames.removeFirst()
            c.events.replaceAll { Clip.Event(it.at - 1, it.name, it.text) }; c.events.removeIf { it.at < 0 }
        }
        val took = System.nanoTime() - start
        spent += took; ticks++; if (took > worst) worst = took
    }

    private fun event(c: Clip, name: String, text: String) { c.events += Clip.Event(c.frames.size, name, text) }

    private fun finish(c: Clip) {
        clip = null; tail = 0; looks.clear()
        val mc = Minecraft.getInstance(); val registries = mc.level?.registryAccess() ?: return
        if (c.frames.size < 20) return
        val e = Library.Entry(System.currentTimeMillis(), c.title, c.frames.size, slain, c.events.filter { it.name == "Drop" }.map { it.text }, Library.version, Clip.dataVersion)
        CompletableFuture.supplyAsync { c.write(registries) }.whenCompleteAsync({ body, error ->
            if (error != null) { KloronAddons.LOGGER.warn("Could not pack the replay", error); return@whenCompleteAsync }
            e.body = body; Library.add(e)
            fun link(text: String, what: String) = Component.literal(text).withStyle { it.withColor(ChatFormatting.AQUA).withClickEvent(ClickEvent.RunCommand("/ka replay $what ${e.id}")) }
            Msg.chat(Component.literal("Replay of ${c.title} ready. ").withStyle(ChatFormatting.GRAY).append(link("[Watch]", "watch")).append(" ").append(link("[Save]", "save")))
        }, mc)
    }

    private val dropRegex = Regex("DROP! +(.+)$")
    private val magicFind = Regex(" *\\(\\+[^()]*Magic Find[^()]*\\)$")
    /** "VERY RARE DROP! (16x Enchanted Blaze Powder) (+179✯ Magic Find)" -> "16x Enchanted Blaze Powder". */
    fun drop(line: String) = dropRegex.find(line)?.let { it.groupValues[1].trim().replace(magicFind, "").trim().let { d -> if (d.startsWith("(") && d.endsWith(")")) d.substring(1, d.length - 1) else d }.take(60) }
    fun onChat(raw: String) { clip?.let { c -> drop(raw.stripFormatting())?.let { event(c, "Drop", it) } } }

    // ---- playing -----------------------------------------------------------------------------------
    private var loading = false

    fun watchLast() = Library.entries.firstOrNull()?.let { watch(it, null) } ?: Msg.chat("No replay yet. Turn on \"Boss replay\" in /ka > Slayers and kill a slayer boss.")
    fun watch(id: Long) = Library.find(id)?.let { watch(it, null) } ?: gone()
    private fun gone() = Msg.chat("That replay is gone. Only the last few unsaved ones are kept, until you close the game.")

    /** [Save] in chat. */
    fun save(id: Long) {
        val e = Library.find(id) ?: return gone()
        val before = e.saved
        if (Library.save(e)) Msg.chat(Component.literal("Replay of ${e.title} ${if (before) "is already saved" else "saved"}. Find it in ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal("/ka replays").withStyle { it.withColor(ChatFormatting.AQUA).withClickEvent(ClickEvent.RunCommand("/ka replays")) }))
    }

    fun watch(e: Library.Entry, back: net.minecraft.client.gui.screens.Screen?) {
        val mc = Minecraft.getInstance(); val world = mc.level ?: return
        if (loading) return
        if (Slayer.phase == Slayer.Phase.BOSS) { Msg.chat("A boss is up - watch the replay after the fight."); return }
        if (e.data > Clip.dataVersion) { Msg.chat("This replay was made on Minecraft ${e.version} and can't be read by ${Library.version}."); return }
        loading = true
        CompletableFuture.supplyAsync { Clip.read(e.load(), world.registryAccess(), e.data).also { it.arena.bake() } }.whenCompleteAsync({ c, error ->
            loading = false
            if (error != null) { KloronAddons.LOGGER.warn("Could not open the replay", error); Msg.chat("This replay can't be opened: the file is damaged."); return@whenCompleteAsync }
            // still where you asked for it: no boss came and you opened no other menu
            if (mc.level === world && Slayer.phase != Slayer.Phase.BOSS && mc.gui.screen() === back) mc.gui.setScreen(ReplayScreen(c, Vec3((mc.player!!.blockX and -16).toDouble(), HIGH, (mc.player!!.blockZ and -16).toDouble()), back))
        }, mc)
    }

    private val playing get() = Minecraft.getInstance().gui.screen() as? ReplayScreen
    @JvmStatic val showing get() = playing != null

    /** What is drawn instead of the live mobs and players. */
    @JvmStatic fun fill(out: MutableList<EntityRenderState>, camera: Vec3) {
        val s = playing ?: return
        val (a, b, f) = s.now()
        val skip = when (view(s, a)) { View.EYES -> s.clip.me; View.BOSS -> s.clip.boss; else -> -1 }
        for (shot in a.shots) if (shot.id != skip) s.cast.pose(shot, b.byId[shot.id], f, s.stage)?.let { it.distanceToCameraSq = camera.distanceToSqr(it.x, it.y, it.z); out += it }
    }

    /** From the boss only while it is there. */
    private fun view(s: ReplayScreen, f: Clip.Frame) = if (s.view == View.BOSS && s.clip.boss(f) == null) View.FREE else s.view

    class Angle(val pos: Vec3, val yaw: Float, val pitch: Float)

    @JvmStatic fun camera(): Angle? {
        val s = playing ?: return null
        val (a, b, f) = s.now()
        fun at(p: Shot) = p.pos.lerp(b.byId[p.id]?.pos?.takeIf { it.distanceToSqr(p.pos) < 64.0 } ?: p.pos, f.toDouble())
        val eyes = a.byId[s.clip.me]?.let { at(it).add(0.0, a.eye.toDouble(), 0.0).also { e -> s.lastEyes = e } } ?: s.lastEyes
        val view = view(s, a)
        if (view == View.EYES) return Angle(eyes.add(s.stage), Mth.rotLerp(f, a.yaw, b.yaw), Mth.lerp(f, a.pitch, b.pitch))
        if (view == View.BOSS) { val boss = s.clip.boss(a)!!; return look(at(boss).add(0.0, boss.eyes, 0.0), eyes, s.stage) }
        // around you, like the third person view: it stops at walls
        val dir = Vec3.directionFromRotation(s.pitch, s.yaw)
        var far = s.distance
        for (i in 0..7) { // the corners around the camera, so it doesn't cut into a wall it looks along
            val from = eyes.add(s.clip.base).add((i and 1) * 0.2 - 0.1, (i shr 1 and 1) * 0.2 - 0.1, (i shr 2 and 1) * 0.2 - 0.1)
            far = minOf(far, from.distanceTo(s.clip.arena.clip(ClipContext(from, from.subtract(dir.scale(s.distance)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).location))
        }
        return Angle(eyes.subtract(dir.scale(far)).add(s.stage), s.yaw, s.pitch)
    }

    private fun look(from: Vec3, to: Vec3, stage: Vec3): Angle {
        val d = to.subtract(from)
        return Angle(from.add(stage), Math.toDegrees(Math.atan2(-d.x, d.z)).toFloat(), Math.toDegrees(-Math.atan2(d.y, Math.hypot(d.x, d.z))).toFloat())
    }

    /** Where you and the boss went so far. */
    fun drawPaths() {
        val s = playing ?: return
        if (!s.paths) return
        for (boss in listOf(false, true)) {
            var from: Vec3? = null
            for (i in 0..s.frame step 3) {
                val f = s.clip.frames[i]
                val to = (if (boss) s.clip.boss(f) else f.byId[s.clip.me])?.pos?.add(s.stage)?.add(0.0, 0.08, 0.0)
                // a gap where it was away, teleported or lifted up
                if (to != null && from != null && from.distanceToSqr(to) in 1e-4..64.0 && kotlin.math.abs(from.y - to.y) < 1) Gizmos.line(from, to, if (!boss) 0xFF7DB8FF.toInt() else f.color.takeIf { c -> c != 0 } ?: 0xFFFF7A5C.toInt(), 3f)
                from = to
            }
        }
    }

    fun check() {
        fun drop(line: String, want: String?) = check(Replay.drop(line) == want) { "replay drop: ${Replay.drop(line)}" }
        drop("VERY RARE DROP! (16x Enchanted Blaze Powder) (+179✯ Magic Find)", "16x Enchanted Blaze Powder")
        drop("INSANE DROP! (High Class Archfiend Dice) (+179% ✯ Magic Find)", "High Class Archfiend Dice")
        drop("RARE DROP! Enchanted Book (Fire Aspect III)", "Enchanted Book (Fire Aspect III)")
        drop("nothing here", null)
        val p = Pose.of(net.minecraft.client.renderer.entity.state.LivingEntityRenderState::class.java)
        fun nums(x: Double, body: Float) = p.read(net.minecraft.client.renderer.entity.state.LivingEntityRenderState().also { it.x = x; it.bodyRot = body }, Vec3(100.0, 0.0, 0.0))
        val s = net.minecraft.client.renderer.entity.state.LivingEntityRenderState()
        p.write(s, p.layout, nums(101.0, 350f), nums(103.0, 10f), 0.5f, Vec3(1000.0, 0.0, 0.0))
        check(s.x == 1002.0 && Mth.wrapDegrees(s.bodyRot) == 0f) { "replay pose: ${s.x} ${s.bodyRot}" } // moved to the stage, turned the short way
        // recorded by a version with other fields in another order and another enum: what it knows is used, the rest stays
        val q = net.minecraft.client.renderer.entity.state.LivingEntityRenderState().also { it.bodyRot = 7f }
        val other = Layout(listOf("EntityRenderState.gone:0", "EntityRenderState.x:3", "LivingEntityRenderState.pose:4:NEW_ONE|SWIMMING"))
        intArrayOf(0, 5f.toRawBits(), 1).let { p.write(q, other, it, it, 0f, Vec3.ZERO) }
        check(q.x == 5.0 && q.bodyRot == 7f && q.pose == net.minecraft.world.entity.Pose.SWIMMING) { "replay layout: ${q.x} ${q.bodyRot} ${q.pose}" }
        Clip.check()
        Library.check()
    }
}
