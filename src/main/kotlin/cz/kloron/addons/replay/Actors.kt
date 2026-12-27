package cz.kloron.addons.replay

import com.mojang.authlib.GameProfile
import net.minecraft.client.Minecraft
import net.minecraft.client.player.RemotePlayer
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.util.Mth
import net.minecraft.util.ProblemReporter
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityAttachment
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.HumanoidArm
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.player.PlayerSkin
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.SwingAnimationType
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.level.storage.TagValueInput
import net.minecraft.world.level.storage.TagValueOutput
import net.minecraft.world.phys.Vec3
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.function.Supplier

/** What a mob or player is and wears, in the game's own save format: that is what a newer Minecraft can read. Rarely changes, so ticks share it. */
class Look(val type: EntityType<*>?, val profile: GameProfile?, val left: Boolean, val tag: CompoundTag, val gear: List<ItemStack>) {
    /** What it was made from, to see quickly that nothing changed. */
    private var values: List<SynchedEntityData.DataValue<*>> = emptyList()
    private var worn: List<ItemStack> = emptyList()
    val skin: Supplier<PlayerSkin>? by lazy { profile?.let { Minecraft.getInstance().skinManager.createLookup(it, false) } }

    companion object {
        /** Not looks, or kept elsewhere (the pose, the name, the gear). */
        private val noise = listOf("Pos", "Motion", "Rotation", "UUID", "Health", "attributes", "Brain", "equipment", "CustomName", "CustomNameVisible", "Air", "Fire", "fall_distance",
            "HurtTime", "HurtByTimestamp", "DeathTime", "PortalCooldown", "active_effects", "Tags", "data", "Passengers", "Glowing", "Age", "Time", "TicksFrozen", "OnGround")

        /** [last] when it still looks like that. */
        fun of(e: Entity, last: Look?): Look {
            val now = e.entityData.nonDefaultValues.orEmpty()
            val worn = if (e is LivingEntity) EquipmentSlot.entries.map { e.getItemBySlot(it) } else emptyList()
            val old = last?.takeIf { it.type === e.type && it.worn.size == worn.size && worn.indices.all { i -> worn[i] === it.worn[i] } }
            if (old != null && same(old.values, now)) return old
            val tag = if (e is Player) CompoundTag() else try {
                TagValueOutput.createWithContext(ProblemReporter.DISCARDING, e.registryAccess()).also(e::saveWithoutId).buildResult().also { noise.forEach(it::remove) }
            } catch (x: Exception) { CompoundTag() }
            val left = e is LivingEntity && e.mainArm == HumanoidArm.LEFT
            if (old != null && old.tag == tag && old.left == left) return old.also { it.values = now }
            val profile = (e as? Player)?.let { Minecraft.getInstance().connection?.getPlayerInfo(it.uuid)?.profile ?: it.gameProfile }
            // a stack can change in place later: copies, without the lore nobody sees on it
            return Look(e.type, profile, left, tag, worn.map { s -> s.copy().also { it.remove(DataComponents.LORE) } }).also { it.worn = worn; it.values = now }
        }

        private fun same(a: List<SynchedEntityData.DataValue<*>>, b: List<SynchedEntityData.DataValue<*>>) = a.size == b.size && a.indices.all { i ->
            a[i].id() == b[i].id() && (a[i].value() === b[i].value() || a[i].value() !is ItemStack && a[i].value() == b[i].value())
        }
    }

    /** It again, never put in the world. Null when this version can't make it. */
    fun build(id: Int): Entity? = try {
        val level = Minecraft.getInstance().level!!
        val e: Entity? = if (profile != null) RemotePlayer(level, profile).also { if (left) it.mainArm = HumanoidArm.LEFT } else type?.create(level, EntitySpawnReason.LOAD)?.also { it.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag)) }
        e?.also {
            it.id = -1000 - id // never the number of a live one
            if (it is LivingEntity) gear.forEachIndexed { i, s -> if (!s.isEmpty) it.setItemSlot(EquipmentSlot.entries[i], s) }
            if (it is Display) it.tick()
        }
    } catch (x: Exception) {
        cz.kloron.addons.KloronAddons.LOGGER.debug("Replay can't make {}: {}", type, x.toString()); null
    }
}

/** What the numbers of a pose are: "class.field:kind", for enums also their constants. Goes to the file, so another version finds its own fields in it. */
class Layout(val names: List<String>) {
    private val at = names.withIndex().associate { (i, n) -> key(n) to i }
    fun find(name: String) = at[name] ?: -1
    val x = find("EntityRenderState.x:3"); val y = find("EntityRenderState.y:3"); val z = find("EntityRenderState.z:3"); val eyes = find("EntityRenderState.eyeHeight:0")
    /** Constants of the enum at [i]. */
    fun constants(i: Int) = names[i].split(':').getOrNull(2)?.split('|').orEmpty()
    companion object { fun key(n: String) = n.split(':').let { "${it[0]}:${it[1]}" } }
}

/** The pose of one kind of mob: every plain number of the game's render state, read and written by name. */
class Pose private constructor(cls: Class<*>) {
    private class F(val field: Field, val name: String, val kind: Int, val blend: Int, val enums: Array<out Any>?)
    private val fields = generateSequence(cls) { it.superclass }.takeWhile { EntityRenderState::class.java.isAssignableFrom(it) }.toList().asReversed().flatMap { c ->
        c.declaredFields.filter { val m = it.modifiers; Modifier.isPublic(m) && !Modifier.isStatic(m) && !Modifier.isFinal(m) && '$' !in it.name && it.name !in skipped }.mapNotNull { f ->
            val kind = when (f.type) { java.lang.Float.TYPE -> 0; Integer.TYPE -> 1; java.lang.Boolean.TYPE -> 2; java.lang.Double.TYPE -> 3; else -> if (f.type.isEnum) 4 else return@mapNotNull null }
            F(f, "${c.simpleName}.${f.name}:$kind" + if (kind == 4) f.type.enumConstants.joinToString("|", ":") { (it as Enum<*>).name } else "", kind, if (f.name in turning) 2 else if (f.name in sliding) 1 else if (f.name == "swingAnimation") 3 else 0, f.type.enumConstants)
        }
    }
    private val armed = ArmedEntityRenderState::class.java.isAssignableFrom(cls)
    val layout = Layout(fields.map { it.name } + if (armed) SWING else emptyList())

    /** Where this version's fields are in a recorded [Layout]; -1 is not there. */
    private class Link(val at: IntArray, val enums: List<List<Any?>?>, val swing: Int)
    private val links = java.util.IdentityHashMap<Layout, Link>()
    private fun link(l: Layout) = links.getOrPut(l) {
        val at = IntArray(fields.size) { l.find(Layout.key(fields[it].name)) }
        Link(at, fields.mapIndexed { i, f -> if (f.kind == 4 && at[i] >= 0) l.constants(at[i]).map { n -> f.enums!!.firstOrNull { (it as Enum<*>).name == n } } else null }, l.find(SWING[0]))
    }

    /** Places are kept from [origin], small enough for a float. */
    fun read(s: EntityRenderState, origin: Vec3): IntArray {
        val out = IntArray(layout.names.size)
        fields.forEachIndexed { i, f ->
            out[i] = when (f.kind) {
                0 -> f.field.getFloat(s).toRawBits()
                1 -> f.field.getInt(s)
                2 -> if (f.field.getBoolean(s)) 1 else 0
                3 -> (f.field.getDouble(s) - when (f.field.name) { "x" -> origin.x; "y" -> origin.y; "z" -> origin.z; else -> 0.0 }).toFloat().toRawBits()
                else -> (f.field.get(s) as Enum<*>?)?.ordinal ?: -1
            }
        }
        if (armed) (s as ArmedEntityRenderState).currentSwing.let { w ->
            out[fields.size] = w?.hand()?.ordinal ?: -1
            if (w != null) { out[fields.size + 1] = w.animation().type().ordinal; out[fields.size + 2] = w.animation().duration(); out[fields.size + 3] = w.durationTicks() }
        }
        return out
    }

    /** Poses [s] [t] of the way from [a] to [b], both recorded as [l], with the places moved by [to]. What wasn't recorded stays as the game made it. */
    fun write(s: EntityRenderState, l: Layout, a: IntArray, b: IntArray, t: Float, to: Vec3) {
        val link = link(l)
        fields.forEachIndexed { k, f ->
            val i = link.at[k]
            if (i >= 0) when (f.kind) {
                0, 3 -> {
                    val x = Float.fromBits(a[i]); val y = Float.fromBits(b[i])
                    val v = when (f.blend) { 1 -> Mth.lerp(t, x, y); 2 -> Mth.rotLerp(t, x, y); 3 -> if (y >= x) Mth.lerp(t, x, y) else x; else -> x } // a new swing starts at 0: no arm going backwards
                    if (f.kind == 0) f.field.setFloat(s, v) else f.field.setDouble(s, v + when (f.field.name) { "x" -> to.x; "y" -> to.y; "z" -> to.z; else -> 0.0 })
                }
                1 -> f.field.setInt(s, a[i])
                2 -> f.field.setBoolean(s, a[i] != 0)
                else -> link.enums[k]!!.getOrNull(a[i]).let { if (it != null || a[i] < 0) f.field.set(s, it) }
            }
        }
        val w = link.swing
        if (armed && w >= 0) (s as ArmedEntityRenderState).currentSwing = InteractionHand.entries.getOrNull(a[w])?.let { hand ->
            SwingAnimationType.entries.getOrNull(a[w + 1])?.let { LivingEntity.SwingDescription(hand, SwingAnimation(it, a[w + 2]), a[w + 3]) }
        }
    }

    companion object {
        private val skipped = setOf("outlineColor", "distanceToCameraSq")
        private val sliding = setOf("x", "y", "z", "ageInTicks", "walkAnimationPos", "xRot")
        private val turning = setOf("bodyRot", "yRot", "entityYRot")
        private val SWING = listOf("swing.hand:1", "swing.type:1", "swing.duration:1", "swing.ticks:1")
        private val all = HashMap<Class<*>, Pose>()
        @Synchronized fun of(cls: Class<*>) = all.getOrPut(cls) { Pose(cls) }
    }
}

/** One mob in one tick; [nums] is its [Pose]. */
class Shot(val id: Int, val look: Look, val name: Component?, val layout: Layout, val nums: IntArray) {
    private fun at(i: Int) = if (i < 0) 0.0 else Float.fromBits(nums[i]).toDouble()
    /** From the clip's origin. */
    val pos: Vec3 by lazy(LazyThreadSafetyMode.NONE) { Vec3(at(layout.x), at(layout.y), at(layout.z)) }
    val eyes get() = at(layout.eyes)
}

/** Draws the shots; a mob is made anew only when its look changes. */
class Cast {
    private class Actor(val look: Look, val entity: Entity?) { var state: EntityRenderState? = null; var made = 0L }
    private val actors = HashMap<Int, Actor>()

    fun pose(a: Shot, b: Shot?, t: Float, to: Vec3): EntityRenderState? {
        val actor = actors[a.id]?.takeIf { it.look === a.look } ?: Actor(a.look, a.look.build(a.id)).also { actors[a.id] = it }
        val e = actor.entity ?: return null
        val now = System.nanoTime()
        // drawn anew every second: skins and heads come from the net a moment later
        val s = actor.state?.takeIf { now - actor.made < 1_000_000_000L } ?: Minecraft.getInstance().entityRenderDispatcher.extractEntity(e, 1f).also {
            it.nameTagAttachment = e.attachments.getNullable(EntityAttachment.NAME_TAG, 0, 0f)
            it.outlineColor = EntityRenderState.NO_OUTLINE; it.shadowPieces.clear()
            actor.state = it; actor.made = now
        }
        // the same mob a tick later, unless it was teleported: then it jumps there like it did
        val n = b?.takeIf { it.layout === a.layout && it.pos.distanceToSqr(a.pos) < 64.0 } ?: a
        Pose.of(s.javaClass).write(s, a.layout, a.nums, n.nums, t, to)
        s.nameTag = a.name
        if (s is AvatarRenderState) a.look.skin?.get()?.let { s.skin = it }
        return s
    }
}
