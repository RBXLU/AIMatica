package dev.aimatica.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.aimatica.build.Structure;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

public final class HologramRenderer {
    private static final int MAX_QUADS = 400_000;
    private static final float INFLATE = 1.004f;
    private static final RandomSource RANDOM = RandomSource.create();

    private record Quad(BakedQuad quad, int x, int y, int z, int color) {}

    private static List<Quad> mesh = List.of();
    private static Hologram meshOwner;
    private static int meshVersion = -1;
    private static long meshTime;

    public static void submit(LevelSubmitContext context) {
        Hologram hologram = Hologram.get();
        Minecraft mc = Minecraft.getInstance();
        if (hologram == null || mc.level == null) return;
        boolean compare = !hologram.follow && ClientConfig.get().hologramHideBuilt;
        if (hologram != meshOwner || hologram.version != meshVersion || compare && mc.level.getGameTime() - meshTime >= 10) {
            mesh = build(hologram, compare);
            meshOwner = hologram;
            meshVersion = hologram.version;
            meshTime = mc.level.getGameTime();
        }
        Vec3 camera = context.levelState().cameraRenderState.pos;
        PoseStack poseStack = context.poseStack();
        poseStack.pushPose();
        poseStack.translate(hologram.origin.getX() - camera.x, hologram.origin.getY() - camera.y, hologram.origin.getZ() - camera.z);
        List<Quad> quads = mesh;
        context.submitNodeCollector().submitCustomGeometry(poseStack, Sheets.translucentBlockItemSheet(), (pose, consumer) -> quads.forEach(q -> emit(pose.pose(), pose, consumer, q)));
        Structure view = hologram.view();
        AABB box = new AABB(Vec3.atLowerCornerOf(view.min()), Vec3.atLowerCornerOf(view.max().offset(1, 1, 1)));
        context.submitNodeCollector().submitShapeOutline(poseStack, Shapes.create(box), RenderTypes.lines(), hologram.follow ? 0xFFFFD040 : 0xFF40E0FF, 2.5f, false);
        poseStack.popPose();
    }

    private static List<Quad> build(Hologram hologram, boolean compare) {
        Minecraft mc = Minecraft.getInstance();
        Structure view = hologram.view();
        Map<BlockPos, BlockState> blocks = view.blocks();
        int alpha = Math.round(ClientConfig.get().hologramOpacity * 255);
        List<Quad> out = new ArrayList<>();
        List<BlockStateModelPart> parts = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
            BlockState state = entry.getValue();
            BlockPos pos = entry.getKey();
            if (state.isAir()) continue;
            int base = 0xFFFFFF;
            if (compare) {
                BlockState world = mc.level.getBlockState(hologram.origin.offset(pos));
                if (world == state) continue;
                if (!world.canBeReplaced()) base = 0xFF5050;
            }
            parts.clear();
            RANDOM.setSeed(42L);
            mc.getModelManager().getBlockStateModelSet().get(state).collectParts(RANDOM, parts);
            for (BlockStateModelPart part : parts) {
                for (Direction side : Direction.values()) {
                    BlockState neighbour = blocks.get(pos.relative(side));
                    if (neighbour == null || !neighbour.isSolidRender()) addQuads(out, part.getQuads(side), state, pos, base, alpha);
                }
                addQuads(out, part.getQuads(null), state, pos, base, alpha);
            }
            if (out.size() > MAX_QUADS) break;
        }
        return out;
    }

    private static void addQuads(List<Quad> out, List<BakedQuad> quads, BlockState state, BlockPos pos, int base, int alpha) {
        for (BakedQuad quad : quads) {
            int rgb = base;
            if (quad.materialInfo().isTinted()) {
                BlockTintSource tint = Minecraft.getInstance().getBlockColors().getTintSource(state, quad.materialInfo().tintIndex());
                if (tint != null) rgb = ARGB.multiply(rgb, tint.color(state));
            }
            float shade = switch (quad.direction()) {
                case UP -> 1f;
                case DOWN -> 0.55f;
                case NORTH, SOUTH -> 0.85f;
                default -> 0.7f;
            };
            out.add(new Quad(quad, pos.getX(), pos.getY(), pos.getZ(), ARGB.color(alpha, ARGB.scaleRGB(rgb, shade))));
        }
    }

    private static void emit(Matrix4f matrix, PoseStack.Pose pose, VertexConsumer consumer, Quad q) {
        Vector3f normal = pose.transformNormal(q.quad.direction().getUnitVec3f(), new Vector3f());
        Vector3f p = new Vector3f();
        for (int i = 0; i < 4; i++) {
            Vector3fc v = q.quad.position(i);
            matrix.transformPosition((v.x() - 0.5f) * INFLATE + 0.5f + q.x, (v.y() - 0.5f) * INFLATE + 0.5f + q.y, (v.z() - 0.5f) * INFLATE + 0.5f + q.z, p);
            long uv = q.quad.packedUV(i);
            consumer.addVertex(p.x, p.y, p.z, q.color, UVPair.unpackU(uv), UVPair.unpackV(uv), OverlayTexture.NO_OVERLAY, LightCoordsUtil.FULL_BRIGHT, normal.x, normal.y, normal.z);
        }
    }
}
