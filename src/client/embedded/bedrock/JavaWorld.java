package embedded.bedrock;

import java.util.ArrayList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Reads Java's actual block shapes and motion contacts on the client thread. */
public final class JavaWorld {
    private JavaWorld() {}
    public static MotionWorld.Sample sample(Entity player, AABB bounds) {
        double[] limits = {bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ};
        for (double value : limits) if (!Double.isFinite(value) || Math.abs(value) > 33_554_432) return null;
        int x0 = (int)Math.floor(bounds.minX) - 1, y0 = (int)Math.floor(bounds.minY) - 1, z0 = (int)Math.floor(bounds.minZ) - 1;
        int x1 = (int)Math.floor(bounds.maxX) + 1, y1 = (int)Math.floor(bounds.maxY) + 1, z1 = (int)Math.floor(bounds.maxZ) + 1;
        if ((long)(x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > 32768) return null;
        var world = player.level();
        var collision = CollisionContext.of(player);
        var boxes = new ArrayList<Float>();
        var contacts = new ArrayList<Integer>();
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            if (world.isOutsideBuildHeight(y)) continue;
            BlockPos pos = new BlockPos(x, y, z);
            if (!world.hasChunkAt(pos)) return null;
            BlockState state = world.getBlockState(pos);
            for (AABB local : state.getCollisionShape(world, pos, collision).toAabbs()) {
                AABB box = local.move(pos);
                if (!box.intersects(bounds)) continue;
                boxes.add((float)box.minX); boxes.add((float)box.minY); boxes.add((float)box.minZ);
                boxes.add((float)box.maxX); boxes.add((float)box.maxY); boxes.add((float)box.maxZ);
                if (boxes.size() > 24576) return null;
            }
            int kind = contact(state);
            if (kind == 1) {
                BlockState below = world.getBlockState(pos.below());
                if (!below.isAir() && !below.is(Blocks.WATER)) kind = 11;
            }
            if ((kind == 6 || kind == 8) && world.getBlockState(pos.above()).isAir()) kind++;
            if (kind != 0) { contacts.add(x); contacts.add(y); contacts.add(z); contacts.add(kind); }
        }
        float[] shapes = new float[boxes.size()];
        for (int i = 0; i < shapes.length; i++) shapes[i] = boxes.get(i);
        int[] cells = new int[contacts.size()];
        for (int i = 0; i < cells.length; i++) cells[i] = contacts.get(i);
        return new MotionWorld.Sample(shapes, new int[0], cells);
    }
    private static int contact(BlockState state) {
        if (state.is(Blocks.SCAFFOLDING)) return 1;
        if (state.is(Blocks.POWDER_SNOW)) return 2;
        if (state.is(Blocks.COBWEB)) return 3;
        if (state.is(Blocks.SWEET_BERRY_BUSH)) return 4;
        if (state.is(Blocks.HONEY_BLOCK)) return 5;
        if (state.is(Blocks.SLIME_BLOCK)) return 12;
        if (state.is(Blocks.BUBBLE_COLUMN)) return state.getValue(BubbleColumnBlock.DRAG_DOWN) ? 8 : 6;
        return state.is(BlockTags.CLIMBABLE) ? 10 : 0;
    }
}
