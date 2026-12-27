package cz.kloron.addons.replay

import com.google.common.collect.LinkedHashMultimap
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import com.mojang.datafixers.DSL
import com.mojang.serialization.Codec
import com.mojang.serialization.Dynamic
import com.mojang.serialization.DynamicOps
import io.netty.buffer.Unpooled
import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.core.RegistryAccess
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtOps
import net.minecraft.nbt.NbtUtils
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.resources.Identifier
import net.minecraft.util.datafix.DataFixers
import net.minecraft.util.datafix.fixes.References
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.DataLayer
import net.minecraft.world.phys.Vec3
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.IdentityHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** A recorded fight: the mobs and players of every tick and the blocks around them. */
class Clip(val title: String, val me: Int, val origin: BlockPos, val arena: Arena) {
    class Frame(val shots: List<Shot>, val yaw: Float, val pitch: Float, val eye: Float, val color: Int) { val byId = shots.associateBy { it.id } }
    class Event(val at: Int, val name: String, val text: String)
    val frames = ArrayList<Frame>(); val events = ArrayList<Event>(); var boss = -1
    val base: Vec3 get() = Vec3.atLowerCornerOf(origin)

    /** The boss, unless Hypixel has put it away high above the fight (while its demons are out). */
    fun boss(f: Frame): Shot? = f.byId[boss]?.takeIf { b -> f.byId[me].let { it == null || kotlin.math.abs(b.pos.y - it.pos.y) < 12 } }

    fun write(registries: RegistryAccess): ByteArray {
        val b = FriendlyByteBuf(Unpooled.buffer(1 shl 20)); val ops = registries.createSerializationContext(NbtOps.INSTANCE)
        try {
            b.writeUtf(title); b.writeVarInt(me); b.writeVarInt(boss); b.writeBlockPos(origin); b.writeBoolean(arena.nether)
            b.writeVarInt(events.size); for (e in events) { b.writeVarInt(e.at); b.writeUtf(e.name); b.writeUtf(e.text) }

            val blocks = LinkedHashMap<BlockState, Int>()
            for (s in arena.sections.values) if (!s.empty) for (y in 0..15) for (z in 0..15) for (x in 0..15) blocks.getOrPut(s.state(x, y, z)) { blocks.size }
            b.writeVarInt(blocks.size); for (k in blocks.keys) b.writeNbt(NbtUtils.writeBlockState(k))
            b.writeVarInt(arena.sections.size)
            for ((key, s) in arena.sections) {
                b.writeLong(key); b.writeBoolean(!s.empty)
                if (!s.empty) { for (y in 0..15) for (z in 0..15) for (x in 0..15) b.writeShort(blocks[s.state(x, y, z)]!!); s.tints.forEach(b::writeInt) }
                b.writeBytes(s.block.data); b.writeBytes(s.sky.data)
            }
            b.writeVarInt(arena.extras.size); for (e in arena.extras) { b.writeBlockPos(e.pos); b.writeNbt(e.tag) }

            val looks = IdentityHashMap<Look, Int>(); val names = LinkedHashMap<Component, Int>(); val poses = IdentityHashMap<Layout, Int>()
            for (f in frames) for (s in f.shots) { looks.getOrPut(s.look) { looks.size }; s.name?.let { names.getOrPut(it) { names.size } }; poses.getOrPut(s.layout) { poses.size } }
            b.writeVarInt(looks.size); for (l in looks.entries.sortedBy { it.value }.map { it.key }) look(b, l, ops)
            b.writeVarInt(names.size); for (n in names.keys) b.writeNbt(pack(ComponentSerialization.CODEC, n, ops))
            b.writeVarInt(poses.size); for (p in poses.entries.sortedBy { it.value }.map { it.key.names }) { b.writeVarInt(p.size); p.forEach { b.writeUtf(it) } }

            b.writeVarInt(frames.size)
            val last = HashMap<Int, Shot>()
            for (f in frames) {
                b.writeFloat(f.yaw); b.writeFloat(f.pitch); b.writeFloat(f.eye); b.writeInt(f.color); b.writeVarInt(f.shots.size)
                for (s in f.shots) {
                    b.writeVarInt(s.id); b.writeVarInt(looks[s.look]!!); b.writeVarInt(s.name?.let { names[it]!! + 1 } ?: 0); b.writeVarInt(poses[s.layout]!!)
                    // only the numbers that changed since the last tick
                    val old = last[s.id]?.takeIf { it.layout === s.layout }?.nums
                    var i = 0
                    while (i < s.nums.size) {
                        var bits = 0
                        for (k in 0 until minOf(8, s.nums.size - i)) if (s.nums[i + k] != (old?.get(i + k) ?: 0)) bits = bits or (1 shl k)
                        b.writeByte(bits)
                        for (k in 0..7) if (bits and (1 shl k) != 0) b.writeInt(s.nums[i + k])
                        i += 8
                    }
                    last[s.id] = s
                }
            }
            val out = ByteArrayOutputStream(b.readableBytes() / 4)
            GZIPOutputStream(out).use { b.readBytes(it, b.readableBytes()) }
            return out.toByteArray()
        } finally { b.release() }
    }

    companion object {
        val dataVersion: Int get() = SharedConstants.getCurrentVersion().dataVersion().version()

        /** [tag] from data version [from] as this version writes it: renamed blocks, items, ... like when an old world is opened. */
        private fun fix(type: DSL.TypeReference, tag: Tag, from: Int): Tag =
            if (from >= dataVersion) tag else DataFixers.getDataFixer().update(type, Dynamic(NbtOps.INSTANCE, tag), from, dataVersion).value

        private fun <T : Any> pack(codec: Codec<T>, value: T, ops: DynamicOps<Tag>) = CompoundTag().also { t -> codec.encodeStart(ops, value).resultOrPartial().ifPresent { t.put("v", it) } }
        /** Null when this version (or server) doesn't know it. */
        private fun <T : Any> unpack(codec: Codec<T>, tag: CompoundTag?, type: DSL.TypeReference, from: Int, ops: DynamicOps<Tag>): T? =
            tag?.get("v")?.let { try { codec.parse(ops, fix(type, it, from)).resultOrPartial().orElse(null) } catch (e: Exception) { null } }

        private fun look(b: FriendlyByteBuf, l: Look, ops: DynamicOps<Tag>) {
            b.writeNbt(l.tag.copy().also { it.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(l.type!!).toString()) }); b.writeBoolean(l.left)
            b.writeBoolean(l.profile != null)
            l.profile?.let { p ->
                b.writeUUID(p.id); b.writeUtf(p.name); val all = p.properties.values()
                b.writeVarInt(all.size); for (x in all) { b.writeUtf(x.name); b.writeUtf(x.value); b.writeUtf(x.signature ?: "") }
            }
            b.writeVarInt(l.gear.size); l.gear.forEach { b.writeNbt(if (it.isEmpty) CompoundTag() else pack(ItemStack.CODEC, it, ops)) }
        }

        private fun look(b: FriendlyByteBuf, from: Int, ops: DynamicOps<Tag>): Look {
            val tag = b.readNbt()!!.let { try { fix(References.ENTITY, it, from) as CompoundTag } catch (e: Exception) { it } }; val left = b.readBoolean()
            val type = Identifier.tryParse(tag.getStringOr("id", ""))?.let { BuiltInRegistries.ENTITY_TYPE.getOptional(it).orElse(null) }
            tag.remove("id")
            val profile = if (!b.readBoolean()) null else {
                val id = b.readUUID(); val name = b.readUtf(); val all = LinkedHashMultimap.create<String, Property>()
                repeat(b.readVarInt()) { val n = b.readUtf(); all.put(n, Property(n, b.readUtf(), b.readUtf().ifEmpty { null })) }
                GameProfile(id, name, PropertyMap(all))
            }
            return Look(type, profile, left, tag, List(b.readVarInt()) { unpack(ItemStack.CODEC, b.readNbt(), References.ITEM_STACK, from, ops) ?: ItemStack.EMPTY })
        }

        /** [from] is the data version of the Minecraft that wrote it. */
        fun read(bytes: ByteArray, registries: RegistryAccess, from: Int): Clip {
            val b = FriendlyByteBuf(Unpooled.wrappedBuffer(GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() })); val ops = registries.createSerializationContext(NbtOps.INSTANCE)
            val title = b.readUtf(); val me = b.readVarInt(); val boss = b.readVarInt(); val origin = b.readBlockPos()
            val arena = Arena(b.readBoolean()); val c = Clip(title, me, origin, arena); c.boss = boss
            repeat(b.readVarInt()) { c.events += Event(b.readVarInt(), b.readUtf(), b.readUtf()) }
            val blocks = ShortArray(b.readVarInt()) { Block.getId(state(b.readNbt()!!, from)).toShort() }
            repeat(b.readVarInt()) {
                val key = b.readLong(); val full = b.readBoolean()
                val ids = if (full) ShortArray(4096) { blocks[b.readUnsignedShort()] } else null
                val tints = IntArray(4) { if (full) b.readInt() else 0 }
                fun light() = DataLayer(ByteArray(2048).also { b.readBytes(it) })
                arena.sections[key] = Arena.Section(null, ids, light(), light(), tints)
            }
            repeat(b.readVarInt()) { val p = b.readBlockPos(); b.readNbt()?.let { t -> try { arena.extras += Arena.Extra(p, fix(References.BLOCK_ENTITY, t, from) as CompoundTag) } catch (e: Exception) { } } }
            val looks = List(b.readVarInt()) { look(b, from, ops) }
            val names = List(b.readVarInt()) { unpack(ComponentSerialization.CODEC, b.readNbt(), References.TEXT_COMPONENT, from, ops) }
            val poses = List(b.readVarInt()) { Layout(List(b.readVarInt()) { b.readUtf() }) }
            val last = HashMap<Int, Shot>()
            repeat(b.readVarInt()) {
                val yaw = b.readFloat(); val pitch = b.readFloat(); val eye = b.readFloat(); val color = b.readInt()
                val shots = List(b.readVarInt()) {
                    val id = b.readVarInt(); val look = looks[b.readVarInt()]; val name = names.getOrNull(b.readVarInt() - 1); val pose = poses[b.readVarInt()]
                    val old = last[id]?.takeIf { it.layout === pose }?.nums
                    val nums = old?.copyOf() ?: IntArray(pose.names.size)
                    var changed = old == null; var i = 0
                    while (i < nums.size) { val bits = b.readByte().toInt(); for (k in 0..7) if (bits and (1 shl k) != 0) { nums[i + k] = b.readInt(); changed = true }; i += 8 }
                    Shot(id, look, name, pose, if (changed) nums else old!!).also { last[id] = it }
                }
                c.frames += Frame(shots, yaw, pitch, eye, color)
            }
            return c
        }
        private fun state(tag: CompoundTag, from: Int) = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, fix(References.BLOCK_STATE, tag, from) as CompoundTag)

        fun check() {
            // a block that was renamed since 1.20
            val old = state(CompoundTag().also { it.putString("Name", "minecraft:grass") }, 3465)
            check(old.block === net.minecraft.world.level.block.Blocks.SHORT_GRASS) { "replay block from 1.20: $old" }
        }
    }
}
