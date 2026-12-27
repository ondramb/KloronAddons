package cz.kloron.addons.replay

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.BiomeColors
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.block.BlockAndTintGetter
import net.minecraft.client.renderer.block.BlockModelLighter
import net.minecraft.client.renderer.block.BlockQuadOutput
import net.minecraft.client.renderer.block.FluidRenderer
import net.minecraft.client.renderer.block.ModelBlockRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState
import net.minecraft.client.renderer.chunk.ChunkSectionLayer
import net.minecraft.client.renderer.culling.Frustum
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.core.BlockPos
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.util.LightCoordsUtil
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.CardinalLighting
import net.minecraft.world.level.ColorResolver
import net.minecraft.world.level.LightLayer
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.DataLayer
import net.minecraft.world.level.chunk.PalettedContainer
import net.minecraft.world.level.lighting.LevelLightEngine
import net.minecraft.world.level.material.FluidState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** The blocks around a fight, with their light, as they were when you came near them. */
class Arena(val nether: Boolean) : BlockAndTintGetter {
    /** 16x16x16 blocks; without [states] it is only air. */
    class Section(val states: PalettedContainer<BlockState>?, val ids: ShortArray?, val block: DataLayer, val sky: DataLayer, val tints: IntArray) {
        fun state(x: Int, y: Int, z: Int): BlockState = states?.get(x, y, z) ?: ids?.let { net.minecraft.world.level.block.Block.stateById(it[(y shl 8) or (z shl 4) or x].toInt() and 0xFFFF) } ?: Blocks.AIR.defaultBlockState()
        val empty get() = states == null && ids == null
    }
    class Extra(val pos: BlockPos, val tag: CompoundTag)
    val sections = HashMap<Long, Section>()
    val extras = ArrayList<Extra>()
    private val seen = HashSet<Long>()

    /** Keeps what is around [at] and isn't kept yet, one chunk a tick so nothing stutters. */
    fun grow(mc: Minecraft, at: BlockPos) {
        val level = mc.level!!; val cx = at.x shr 4; val cy = at.y shr 4; val cz = at.z shr 4
        for (r in 0..REACH) for (x in cx - r..cx + r) for (z in cz - r..cz + r) {
            if (maxOf(kotlin.math.abs(x - cx), kotlin.math.abs(z - cz)) != r) continue
            var fresh = false
            for (y in (cy - UP).coerceAtLeast(level.minSectionY)..(cy + UP).coerceAtMost(level.maxSectionY)) {
                val key = SectionPos.asLong(x, y, z)
                if (key in seen) continue
                val chunk = level.chunkSource.getChunkNow(x, z) ?: break
                seen += key; fresh = true
                val s = chunk.getSection(level.getSectionIndexFromSectionY(y))
                val mid = BlockPos(x * 16 + 8, y * 16 + 8, z * 16 + 8)
                fun light(l: LightLayer) = level.lightEngine.getLayerListener(l).getDataLayerData(SectionPos.of(x, y, z))?.copy() ?: DataLayer(level.getBrightness(l, mid))
                sections[key] = Section(if (s.hasOnlyAir()) null else s.states.copy(), null, light(LightLayer.BLOCK), light(LightLayer.SKY), if (s.hasOnlyAir()) IntArray(4) else IntArray(4) { level.getBlockTint(mid, resolvers[it]) })
                for ((pos, e) in chunk.blockEntities) if (pos.y shr 4 == y && mc.blockEntityRenderDispatcher.getRenderer<BlockEntity, BlockEntityRenderState>(e) != null)
                    extras += Extra(pos.immutable(), e.saveWithFullMetadata(level.registryAccess()))
            }
            if (fresh) return
        }
    }

    // ---- as a world to look at -----------------------------------------------------------------------
    private fun at(p: BlockPos) = sections[SectionPos.asLong(p)]
    override fun getBlockState(p: BlockPos): BlockState = at(p)?.state(p.x and 15, p.y and 15, p.z and 15) ?: Blocks.AIR.defaultBlockState()
    override fun getFluidState(p: BlockPos): FluidState = getBlockState(p).fluidState
    override fun getBlockEntity(p: BlockPos): BlockEntity? = null
    override fun getHeight() = 4064
    override fun getMinY() = -2032
    override fun getLightEngine(): LevelLightEngine = LevelLightEngine.EMPTY
    override fun getBrightness(l: LightLayer, p: BlockPos): Int = at(p)?.let { (if (l == LightLayer.SKY) it.sky else it.block).get(p.x and 15, p.y and 15, p.z and 15) } ?: 0
    override fun getRawBrightness(p: BlockPos, darken: Int) = maxOf(getBrightness(LightLayer.BLOCK, p), getBrightness(LightLayer.SKY, p) - darken)
    override fun cardinalLighting(): CardinalLighting = if (nether) CardinalLighting.NETHER else CardinalLighting.DEFAULT
    override fun getBlockTint(p: BlockPos, r: ColorResolver) = at(p)?.tints?.getOrNull(resolvers.indexOf(r)) ?: -1

    // ---- drawing -------------------------------------------------------------------------------------
    /** Quads of one section, seven numbers a corner: place, texture, colour, light. */
    private class Quads : VertexConsumer {
        var a = IntArray(1024); var n = 0
        override fun addVertex(x: Float, y: Float, z: Float): VertexConsumer {
            if (n + SIZE > a.size) a = a.copyOf(a.size * 2)
            a[n] = x.toRawBits(); a[n + 1] = y.toRawBits(); a[n + 2] = z.toRawBits(); a[n + 5] = -1; n += SIZE
            return this
        }
        override fun setColor(c: Int): VertexConsumer { a[n - 2] = c; return this }
        override fun setColor(r: Int, g: Int, b: Int, alpha: Int) = setColor((alpha shl 24) or (r shl 16) or (g shl 8) or b)
        override fun setUv(u: Float, v: Float): VertexConsumer { a[n - 4] = u.toRawBits(); a[n - 3] = v.toRawBits(); return this }
        override fun setUv1(u: Int, v: Int) = this
        override fun setUv2(u: Int, v: Int): VertexConsumer { a[n - 1] = (u and 0xFFFF) or (v shl 16); return this }
        override fun setUv3(u: Float, v: Float) = this
        override fun setNormal(x: Float, y: Float, z: Float) = this
        override fun setLineWidth(w: Float) = this
        private fun f(i: Int) = Float.fromBits(a[i])

        /** Those facing the camera at [cx], [cy], [cz] (from this section's corner). */
        fun emit(out: VertexConsumer, cx: Float, cy: Float, cz: Float) {
            var q = 0
            while (q < n) {
                val x = f(q); val y = f(q + 1); val z = f(q + 2)
                val ax = f(q + SIZE) - x; val ay = f(q + SIZE + 1) - y; val az = f(q + SIZE + 2) - z
                val bx = f(q + SIZE * 2) - x; val by = f(q + SIZE * 2 + 1) - y; val bz = f(q + SIZE * 2 + 2) - z
                if ((ay * bz - az * by) * (cx - x) + (az * bx - ax * bz) * (cy - y) + (ax * by - ay * bx) * (cz - z) > 0f)
                    for (i in q until q + SIZE * 4 step SIZE) out.addVertex(f(i) - cx, f(i + 1) - cy, f(i + 2) - cz).setColor(a[i + 5]).setUv(f(i + 3), f(i + 4)).setLight(a[i + 6]).setNormal(0f, 1f, 0f)
                q += SIZE * 4
            }
        }
    }
    private class Mesh(val x: Int, val y: Int, val z: Int, val layers: Map<ChunkSectionLayer, Quads>)
    private var meshes: List<Mesh> = emptyList()
    private class Thing(val pos: BlockPos, val entity: BlockEntity, val renderer: BlockEntityRenderer<BlockEntity, BlockEntityRenderState>, val state: BlockEntityRenderState)
    private var things: List<Thing>? = null
    val quads get() = meshes.sumOf { m -> m.layers.values.sumOf { it.n } } / SIZE / 4

    /** Slow (up to a second): off the render thread. */
    fun bake() {
        val mc = Minecraft.getInstance()
        val models = mc.modelManager.blockStateModelSet
        meshes = sections.entries.filter { !it.value.empty }.parallelStream().map { (key, s) ->
            BlockModelLighter.enableCaching()
            try {
                val ox = SectionPos.x(key) * 16; val oy = SectionPos.y(key) * 16; val oz = SectionPos.z(key) * 16
                val layers = java.util.EnumMap<ChunkSectionLayer, Quads>(ChunkSectionLayer::class.java)
                fun to(l: ChunkSectionLayer) = layers.getOrPut(l) { Quads() }
                val blocks = ModelBlockRenderer(true, true, mc.blockColors); val fluids = FluidRenderer(mc.modelManager.fluidStateModelSet)
                val out = BlockQuadOutput { x, y, z, quad, i -> to(quad.materialInfo().layer()).putBlockBakedQuad(x, y, z, quad, i) }
                val p = BlockPos.MutableBlockPos()
                for (y in 0..15) for (z in 0..15) for (x in 0..15) {
                    val state = s.state(x, y, z)
                    if (state.isAir) continue
                    p.set(ox + x, oy + y, oz + z)
                    if (!state.fluidState.isEmpty) fluids.tesselate(this, p, { to(it) }, state, state.fluidState)
                    if (state.renderShape == RenderShape.MODEL) blocks.tesselateBlock(out, x.toFloat(), y.toFloat(), z.toFloat(), this, p, state, models.get(state), state.getSeed(p))
                }
                Mesh(ox, oy, oz, layers)
            } finally { BlockModelLighter.clearCache() }
        }.toList()
    }

    /** Draws it with the real place [origin] put at [stage]. */
    fun submit(collector: SubmitNodeCollector, poses: PoseStack, camera: CameraRenderState, frustum: Frustum, origin: Vec3, stage: Vec3) {
        val cam = camera.pos.subtract(stage).add(origin) // where the camera would be in the real world
        val shift = stage.subtract(origin)
        val seen = meshes.filter { frustum.isVisible(AABB(it.x + shift.x, it.y + shift.y, it.z + shift.z, it.x + 16 + shift.x, it.y + 16 + shift.y, it.z + 16 + shift.z)) }
        for (layer in ChunkSectionLayer.entries) {
            val type = when (layer) { ChunkSectionLayer.SOLID -> RenderTypes.solidMovingBlock(); ChunkSectionLayer.CUTOUT -> RenderTypes.cutoutMovingBlock(); else -> RenderTypes.translucentMovingBlock() }
            val list = seen.filter { layer in it.layers }
            if (list.isNotEmpty()) collector.submitCustomGeometry(poses, type) { _, out ->
                for (m in list) m.layers[layer]!!.emit(out, (cam.x - m.x).toFloat(), (cam.y - m.y).toFloat(), (cam.z - m.z).toFloat())
            }
        }
        val dispatcher = Minecraft.getInstance().blockEntityRenderDispatcher
        for (t in things ?: extras.mapNotNull(::thing).also { things = it }) {
            val d = Vec3.atLowerCornerOf(t.pos).subtract(cam)
            if (d.lengthSqr() > 48.0 * 48.0) continue
            extract(t) // every frame like the game does: skins of heads come later
            poses.pushPose(); poses.translate(d.x, d.y, d.z)
            dispatcher.submit(t.state, poses, collector, camera)
            poses.popPose()
        }
    }

    /** A head, chest, sign, ... as the game draws it. */
    private fun thing(e: Extra): Thing? = try {
        val mc = Minecraft.getInstance(); val level = mc.level!!
        val b = BlockEntity.loadStatic(e.pos, getBlockState(e.pos), e.tag, level.registryAccess())!!.also { it.setLevel(level) }
        val r = mc.blockEntityRenderDispatcher.getRenderer<BlockEntity, BlockEntityRenderState>(b)!!
        Thing(e.pos, b, r, r.createRenderState()).also(::extract)
    } catch (x: Exception) { null }
    private fun extract(t: Thing) {
        t.renderer.extractRenderState(t.entity, t.state, 0f, Vec3.atCenterOf(t.pos), null)
        t.state.lightCoords = LightCoordsUtil.pack(getBrightness(LightLayer.BLOCK, t.pos), getBrightness(LightLayer.SKY, t.pos))
    }

    companion object {
        private const val SIZE = 7
        /** Chunks to each side and up / down. */
        private const val REACH = 2
        private const val UP = 2
        val resolvers = listOf(BiomeColors.GRASS_COLOR_RESOLVER, BiomeColors.FOLIAGE_COLOR_RESOLVER, BiomeColors.DRY_FOLIAGE_COLOR_RESOLVER, BiomeColors.WATER_COLOR_RESOLVER)
    }
}
