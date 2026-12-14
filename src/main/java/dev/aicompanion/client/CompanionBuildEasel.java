package dev.aicompanion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;

/** Local +Z faces the player, +X is right. The origin is on the ground between the front feet. */
final class CompanionBuildEasel {
    static final float LEAN = 13, BOTTOM = .355F, SIDE = 1.54F, HALF_WIDTH = dev.aicompanion.entity.CompanionBuildStand.HALF_WIDTH;
    private static final float POST = SIDE / 2 + .065F;
    private static final int OAK = 0xffffd18b, EDGE = 0xffc99860, IRON = 0xff625854, STEEL = 0xfff0e7da;
    private static final int[] SIDES = {-1, 1};
    private static final int RUBBER = 0xff383339, GOLD = 0xffffc71a;
    private static final RenderType SOLID = RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS);
    private static final ResourceLocation GRAIN = texture("stripped_birch_log"), END = texture("stripped_oak_log_top"),
            PLANKS = texture("spruce_planks"), METAL = texture("iron_block"), PLAIN = texture("snow");

    private static ResourceLocation texture(String name) {
        return ResourceLocation.withDefaultNamespace("block/" + name);
    }

    private final PoseStack pose;
    private final VertexConsumer out;
    private final int light;
    private final TextureAtlasSprite oak, end, boards, iron, plain;

    private CompanionBuildEasel(PoseStack pose, VertexConsumer out, int light) {
        this.pose = pose;
        this.out = out;
        this.light = light;
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        oak = atlas.apply(GRAIN);
        end = atlas.apply(END);
        boards = atlas.apply(PLANKS);
        iron = atlas.apply(METAL);
        plain = atlas.apply(PLAIN);
    }

    static void draw(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 base, Direction facing, double distanceSq, boolean shadowPass) {
        var level = Minecraft.getInstance().level;
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(base.add(0, 1, 0)));
        var model = new CompanionBuildEasel(pose, buffers.getBuffer(SOLID), light);
        model.stand(distanceSq < 32 * 32);
        // The props are decorative. Omit them on a ledge or in an obstruction instead of floating in mid-air.
        boolean tools = distanceSq < 24 * 24 && clearGround(base, facing);
        if (tools) model.tools();
        buffers.endBatch(SOLID);
        if (!shadowPass && distanceSq < 24 * 24) {
            var shadow = buffers.getBuffer(RenderType.debugQuads());
            for (int side : SIDES) {
                float x = side * POST;
                shade(pose, shadow, x, -.03F, .25F, .25F);
                shade(pose, shadow, x, -1, .22F, .22F);
            }
            if (tools) {
                shade(pose, shadow, .63F, .48F, .34F, .25F);
                shade(pose, shadow, -.88F, .52F, .15F, .46F);
            }
            buffers.endBatch(RenderType.debugQuads());
        }
    }

    private static boolean clearGround(Vec3 base, Direction facing) {
        var level = Minecraft.getInstance().level;
        for (int i = -2; i <= 2; i++) {
            Vec3 at = base.relative(facing, .54).relative(facing.getCounterClockWise(), i * .5);
            BlockPos pos = BlockPos.containing(at.add(0, -.01, 0));
            var floor = level.getBlockState(pos).getCollisionShape(level, pos);
            if (floor.isEmpty() || Math.abs(pos.getY() + floor.max(Direction.Axis.Y) - at.y) > .01
                    || !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return false;
        }
        return true;
    }

    private static void shade(PoseStack pose, VertexConsumer out, float x, float z, float w, float d) {
        for (int i = 0; i < 3; i++) {
            float a = w / 2 + i * .032F, b = d / 2 + i * .032F, y = .002F + .0005F * i;
            int color = (49 - i * 12) << 24;
            var mat = pose.last().pose();
            out.addVertex(mat, x - a, y, z - b).setColor(color);
            out.addVertex(mat, x - a, y, z + b).setColor(color);
            out.addVertex(mat, x + a, y, z + b).setColor(color);
            out.addVertex(mat, x + a, y, z - b).setColor(color);
        }
    }

    private void stand(boolean close) {
        pose.pushPose();
        pose.translate(0, 0, -1);
        pose.mulPose(Axis.XP.rotationDegrees(LEAN));
        for (int side : SIDES) box(oak, EDGE, side * POST, -.01F, 0, .122F, 2.02F, .13F);
        box(boards, -1, 0, .29F, 0, 1.56F, .11F, .086F);
        box(boards, -1, 0, 1.71F, 0, 1.56F, .12F, .086F);
        pose.popPose();

        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(-LEAN));
        box(boards, -1, 0, BOTTOM - .014F, -.052F, SIDE + .024F, SIDE + .028F, .09F);
        for (int side : SIDES) {
            float x = side * POST;
            box(oak, OAK, x, -.015F, -.04F, .13F, 2.035F, .15F);
            if (!close) continue;
            box(end, -1, x, -.012F, .04F, .145F, .145F, .022F);
            box(oak, EDGE, x - side * .057F, BOTTOM, .036F, .016F, SIDE, .008F);
            box(iron, IRON, x, 1.867F, -.038F, .161F, .168F, .204F);
            box(iron, STEEL, x, 1.919F, .076F, .061F, .061F, .027F);
            box(iron, STEEL, side * .925F, 1.91F, -.063F, .027F, .068F, .065F);
        }
        box(oak, OAK, 0, BOTTOM + SIDE, -.039F, SIDE, .122F, .146F);
        box(oak, EDGE, 0, BOTTOM - .117F, -.038F, SIDE, .117F, .14F);
        if (close) {
            box(oak, EDGE, 0, BOTTOM + SIDE, .035F, SIDE, .014F, .008F);
            box(oak, 0xffffe4ba, 0, 1.998F, .035F, SIDE, .016F, .008F);
        }
        wing(close);
        pose.popPose();

        // Keep the chalk shelf level even though the slate leans away from the viewer.
        box(oak, OAK, 0, .221F, .045F, 1.58F, .066F, .237F);
        if (!close) return;
        box(oak, EDGE, 0, .219F, .165F, 1.59F, .031F, .013F);
        for (int side : SIDES) {
            box(oak, EDGE, side * .72F, .155F, .01F, .085F, .066F, .155F);
            chain(side);
        }
        pose.pushPose();
        pose.translate(-.41F, .288F, .059F);
        pose.mulPose(Axis.YP.rotationDegrees(18));
        box(plain, -1, 0, 0, 0, .17F, .042F, .041F);
        pose.popPose();
        box(plain, -1, -.194F, .288F, .09F, .099F, .04F, .042F);
        box(oak, EDGE, .363F, .288F, .017F, .34F, .028F, .13F);
        box(plain, 0xff5b5457, .363F, .316F, .017F, .328F, .055F, .125F);
        for (int i = 0; i < 4; i++) box(plain, 0xff756b6e, .24F + i * .081F, .37F, .017F, .026F, .003F, .124F);
    }

    private void wing(boolean close) {
        pose.pushPose();
        CompanionBuildSheet.mount(pose);
        float w = CompanionBuildSheet.WIDTH, h = CompanionBuildSheet.HEIGHT;
        box(boards, -1, w / 2, -.065F, -.056F, w + .13F, h + .13F, .08F);
        for (int side : SIDES) {
            float x = side < 0 ? -.036F : w + .036F;
            float y = side < 0 ? -.07F : h;
            box(oak, OAK, x, -.07F, -.037F, .072F, h + .14F, .09F);
            box(oak, OAK, w / 2, y, -.037F, w, .07F, .09F);
            if (!close) continue;
            // Two hinge leaves, a central knuckle and the exposed screw heads.
            float hinge = side < 0 ? .20F : h - .34F;
            box(iron, IRON, -.088F, hinge, .031F, .155F, .14F, .05F);
            box(iron, STEEL, -.088F, hinge - .009F, .054F, .037F, .158F, .044F);
            for (int leaf : SIDES) for (int screw : SIDES)
                box(iron, STEEL, -.088F + leaf * .052F, hinge + .06F + screw * .036F, .058F, .018F, .018F, .012F);
            float pin = side < 0 ? .088F : w - .088F;
            box(iron, 0xffe08752, pin, h - .034F, .018F, .079F, .075F, .03F);
            box(iron, 0xffffb878, pin, h - .011F, .036F, .028F, .028F, .013F);
        }
        if (close) {
            float x = w + .036F;
            box(plain, 0xffbb291b, x, .56F, .044F, .054F, .31F, .055F);
            box(plain, 0xfff05c31, x - .012F, .56F, .073F, .013F, .31F, .004F);
            box(oak, 0xffffe7ae, x, .87F, .044F, .047F, .04F, .046F);
            box(oak, OAK, x, .91F, .044F, .031F, .03F, .031F);
            box(plain, RUBBER, x, .94F, .044F, .016F, .03F, .016F);
            box(iron, 0xffd69342, x, .603F, .045F, .087F, .071F, .092F);
        }
        pose.popPose();
    }

    private void chain(int side) {
        for (int i = 0; i <= 10; i++) {
            float t = i / 10F, z = -.20F - t * .64F, y = .69F - .33F * t * (1 - t);
            if (i == 0 || i == 10) {
                box(iron, IRON, side * .905F, y - .048F, z, .034F, .104F, .107F);
                box(iron, STEEL, side * .932F, y - .022F, z, .027F, .049F, .049F);
            } else {
                float x = side * .929F;
                if (i % 2 == 0) box(iron, 0xffada6a0, x, y - .009F, z, .041F, .018F, .085F);
                else {
                    box(iron, IRON, x, y - .025F, z, .022F, .05F, .079F);
                    box(iron, STEEL, x, y + .009F, z, .023F, .016F, .077F);
                }
            }
        }
    }

    private void tools() {
        // A try square with a riveted stock and graduations on the steel blade.
        pose.pushPose();
        pose.translate(-.87F, .004F, .51F);
        pose.mulPose(Axis.YP.rotationDegrees(-13));
        box(boards, -1, 0, 0, 0, .102F, .083F, .51F);
        box(end, -1, 0, .005F, .255F, .092F, .073F, .008F);
        box(iron, STEEL, .30F, .012F, -.165F, .50F, .043F, .105F);
        for (int i = 0; i < 2; i++) box(iron, STEEL, 0, .083F, i * .28F - .17F, .032F, .005F, .032F);
        for (int i = 1; i < 13; i++) {
            float size = i % 4 == 0 ? .057F : .026F;
            box(plain, IRON, .051F + i * .039F, .055F, -.113F - size / 2, .008F, .003F, size);
        }
        pose.popPose();

        // Stepped rubber bumpers, yellow side plates, locking tab and the extended blade.
        pose.pushPose();
        pose.translate(.62F, .004F, .47F);
        pose.mulPose(Axis.YP.rotationDegrees(8));
        pose.scale(.95F, .94F, .95F);
        box(plain, RUBBER, 0, 0, 0, .283F, .285F, .208F);
        box(plain, RUBBER, 0, .039F, 0, .329F, .202F, .205F);
        box(plain, RUBBER, 0, .279F, 0, .191F, .037F, .195F);
        box(plain, 0xff504950, 0, .314F, 0, .157F, .008F, .15F);
        box(plain, GOLD, 0, .022F, 0, .246F, .243F, .226F);
        box(plain, GOLD, 0, .062F, 0, .292F, .16F, .226F);
        box(plain, GOLD, 0, .258F, 0, .163F, .03F, .226F);
        box(plain, GOLD, -.125F, .235F, 0, .073F, .052F, .162F);
        for (int side : SIDES) {
            box(plain, RUBBER, .006F, .086F, side * .115F, .134F, .122F, .016F);
            box(plain, 0xff464146, .006F, .099F, side * .124F, .105F, .094F, .006F);
        }
        box(plain, GOLD, -.153F, .104F, 0, .052F, .136F, .166F);
        box(plain, RUBBER, -.178F, .135F, 0, .043F, .081F, .12F);
        box(plain, GOLD, -.382F, .012F, 0, .51F, .022F, .083F);
        for (int i = 0; i < 11; i++) box(plain, RUBBER, -.203F - i * .039F, .034F, .019F, .009F, .003F, i % 3 == 0 ? .044F : .022F);
        box(iron, STEEL, -.642F, 0, 0, .019F, .056F, .094F);
        box(iron, STEEL, -.607F, .034F, 0, .059F, .017F, .085F);
        pose.popPose();

        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.translate(-.20F + i * .072F, .003F, i == 1 ? .55F : .68F);
            pose.mulPose(Axis.YP.rotationDegrees(25 - i * 27));
            box(oak, OAK, 0, 0, 0, .066F, .024F, .039F);
            pose.popPose();
        }
    }

    /** Centre in X/Z, bottom in Y. Keep the narrow faces in proportion when sampling the block atlas. */
    private void box(TextureAtlasSprite sprite, int tint, float x, float y, float z, float w, float h, float d) {
        float l = x - w / 2, r = x + w / 2, t = y + h, f = z + d / 2, b = z - d / 2;
        face(sprite, tint, l, y, f, w, 0, 0, 0, h, 0, 0, 0, 1);
        face(sprite, tint, r, y, b, -w, 0, 0, 0, h, 0, 0, 0, -1);
        face(sprite, tint, r, y, f, 0, 0, -d, 0, h, 0, 1, 0, 0);
        face(sprite, tint, l, y, b, 0, 0, d, 0, h, 0, -1, 0, 0);
        face(sprite, tint, l, t, f, w, 0, 0, 0, 0, -d, 0, 1, 0);
        face(sprite, tint, l, y, b, w, 0, 0, 0, 0, d, 0, -1, 0);
    }

    private void face(TextureAtlasSprite sprite, int tint, float x, float y, float z,
                      float ux, float uy, float uz, float vx, float vy, float vz, int nx, int ny, int nz) {
        float width = Math.abs(ux + uy + uz), height = Math.abs(vx + vy + vz);
        boolean rotate = sprite == oak && width > height;
        float u = sprite.getU0(), v = sprite.getV0();
        float u1 = sprite == end ? sprite.getU1() : sprite.getU(Math.clamp((rotate ? height : width) * 1.8F, .25F, 1F));
        float v1 = sprite == end ? sprite.getV1() : sprite.getV(Math.clamp((rotate ? width : height) * 1.8F, .25F, 1F));
        vertex(x, y, z, u, v1, nx, ny, nz, tint);
        vertex(x + ux, y + uy, z + uz, rotate ? u : u1, rotate ? v : v1, nx, ny, nz, tint);
        vertex(x + ux + vx, y + uy + vy, z + uz + vz, u1, v, nx, ny, nz, tint);
        vertex(x + vx, y + vy, z + vz, rotate ? u1 : u, rotate ? v1 : v, nx, ny, nz, tint);
    }

    private void vertex(float x, float y, float z, float u, float v, int nx, int ny, int nz, int color) {
        out.addVertex(pose.last(), x, y, z).setColor(color).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), nx, ny, nz);
    }
}
