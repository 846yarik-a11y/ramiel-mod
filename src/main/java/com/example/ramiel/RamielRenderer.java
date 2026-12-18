package com.example.ramiel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Draws Ramiel procedurally (no texture / model file needed): a glassy blue octahedron with a red core.
 *
 *  morph  (0..1): panels split apart and the shape spikes - used while charging / firing.
 *  drill  (0..1): body pinches into a long drill pointing down.
 */
public class RamielRenderer extends EntityRenderer<RamielEntity> {
    private static final float R = RamielEntity.R;
    private static final int BODY = 0x5A3C8CFF;   // ARGB
    private static final int TIP  = 0xA0B4E6FF;
    private static final int CORE = 0xFFFF2A2A;

    public RamielRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(RamielEntity entity) {
        return ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    }

    @Override
    public void render(RamielEntity e, float yaw, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        float m = Mth.lerp(pt, e.morphO, e.morphC);
        float d = Mth.lerp(pt, e.drillO, e.drillC);
        float spin = Mth.lerp(pt, e.spinO, e.spinC);

        ps.pushPose();
        ps.translate(0.0, R, 0.0);
        ps.mulPose(Axis.YP.rotationDegrees(spin));

        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        Matrix4f mat = ps.last().pose();

        float eq   = R * (1.0F - 0.45F * m - 0.5F * d);
        float top  = R * (1.0F + 0.5F * m - 0.2F * d);
        float bot  = -(R + 0.5F * R * m + RamielEntity.DRILL_EXT * d);
        drawOcta(vc, mat, eq, top, bot, m, BODY, TIP);

        // red core
        float c = R * 0.22F * (1.0F + 0.15F * Mth.sin((e.tickCount + pt) * 0.3F));
        drawOcta(vc, mat, c, c, -c, 0.0F, CORE, CORE);

        ps.popPose();
    }

    private static void drawOcta(VertexConsumer vc, Matrix4f mat, float eq, float top, float bot,
                                 float morph, int bodyColor, int tipColor) {
        float[][] v = {
                {0, top, 0}, {0, bot, 0},
                {eq, 0, 0}, {0, 0, eq}, {-eq, 0, 0}, {0, 0, -eq}
        };
        int[][] faces = {
                {0, 2, 3}, {0, 3, 4}, {0, 4, 5}, {0, 5, 2},
                {1, 3, 2}, {1, 4, 3}, {1, 5, 4}, {1, 2, 5}
        };
        float shrink = 1.0F - 0.3F * morph;
        float push = R * 0.14F * morph;

        for (int[] f : faces) {
            float[] a = v[f[0]], b = v[f[1]], c = v[f[2]];
            float gx = (a[0] + b[0] + c[0]) / 3F, gy = (a[1] + b[1] + c[1]) / 3F, gz = (a[2] + b[2] + c[2]) / 3F;
            float len = Mth.sqrt(gx * gx + gy * gy + gz * gz) + 1e-4F;
            float nx = gx / len * push, ny = gy / len * push, nz = gz / len * push;

            float[] pa = {gx + (a[0] - gx) * shrink + nx, gy + (a[1] - gy) * shrink + ny, gz + (a[2] - gz) * shrink + nz};
            float[] pb = {gx + (b[0] - gx) * shrink + nx, gy + (b[1] - gy) * shrink + ny, gz + (b[2] - gz) * shrink + nz};
            float[] pc = {gx + (c[0] - gx) * shrink + nx, gy + (c[1] - gy) * shrink + ny, gz + (c[2] - gz) * shrink + nz};

            int ca = f[0] < 2 ? tipColor : bodyColor;
            int cb = f[1] < 2 ? tipColor : bodyColor;
            int cc = f[2] < 2 ? tipColor : bodyColor;

            // both windings so the faces are visible from inside and outside
            vtx(vc, mat, pa, ca); vtx(vc, mat, pb, cb); vtx(vc, mat, pc, cc); vtx(vc, mat, pc, cc);
            vtx(vc, mat, pc, cc); vtx(vc, mat, pb, cb); vtx(vc, mat, pa, ca); vtx(vc, mat, pa, ca);
        }
    }

    private static void vtx(VertexConsumer vc, Matrix4f mat, float[] p, int argb) {
        vc.addVertex(mat, p[0], p[1], p[2])
          .setColor((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF);
    }
}
