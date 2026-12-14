package org.ssoggy.ssoggysouls.hrm;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.ssoggy.ssoggysouls.SSoggySouls;
import org.ssoggy.ssoggysouls.hrm.dlc.util.RPStatic;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RevivalStructureListenerTest {

    private RevivalStructureListener listener;
    private World world;
    private Map<String, Set<Material>> savedTags;

    @BeforeEach
    void setUp() {
        listener = new RevivalStructureListener(mock(SSoggySouls.class));
        world = mock(World.class);
        savedTags = RPStatic.BLOCK_TAGS;
        RPStatic.BLOCK_TAGS = new java.util.HashMap<>(Map.of(
                "fence-blocktag", Set.of(Material.OAK_FENCE),
                "ore-blocktag", Set.of(Material.BEACON),
                "soul-sand-blocktag", Set.of(Material.SOUL_SAND),
                "stair-blocktag", Set.of(Material.OAK_STAIRS),
                "flower-blocktag", Set.of(Material.WITHER_ROSE)));
    }

    @AfterEach
    void tearDown() {
        RPStatic.BLOCK_TAGS = savedTags;
    }

    /** Head at (10, 65, 10): fence at 64, ore at 63, base ring at 63, roses at 64 corners. */
    private Block headBlockWith(Map<String, Material> overrides) {
        Block head = mock(Block.class);
        when(head.getX()).thenReturn(10);
        when(head.getY()).thenReturn(65);
        when(head.getZ()).thenReturn(10);
        when(head.getWorld()).thenReturn(world);
        when(head.getType()).thenReturn(Material.PLAYER_HEAD);

        int hx = 10, hy = 65, hz = 10;
        // defaults for a complete structure
        Map<Long, Material> types = new java.util.HashMap<>();
        types.put(key(hx, hy - 1, hz), Material.OAK_FENCE);
        types.put(key(hx, hy - 2, hz), Material.BEACON);
        for (int[] c : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
            types.put(key(hx + c[0], hy - 2, hz + c[1]), Material.SOUL_SAND);
            types.put(key(hx + c[0], hy - 1, hz + c[1]), Material.WITHER_ROSE);
        }
        types.put(key(hx, hy - 2, hz - 1), Material.OAK_STAIRS);
        types.put(key(hx - 1, hy - 2, hz), Material.OAK_STAIRS);
        types.put(key(hx + 1, hy - 2, hz), Material.OAK_STAIRS);
        types.put(key(hx, hy - 2, hz + 1), Material.OAK_STAIRS);
        // apply overrides ("pos=x,y,z" -> material)
        overrides.forEach((pos, mat) -> {
            String[] p = pos.split(",");
            types.put(key(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])), mat);
        });

        when(world.getBlockAt(org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt()))
                .thenAnswer(inv -> {
                    int x = inv.getArgument(0), y = inv.getArgument(1), z = inv.getArgument(2);
                    Block b = mock(Block.class);
                    when(b.getType()).thenReturn(types.getOrDefault(key(x, y, z), Material.AIR));
                    when(b.getX()).thenReturn(x);
                    when(b.getY()).thenReturn(y);
                    when(b.getZ()).thenReturn(z);
                    when(b.getWorld()).thenReturn(world);
                    return b;
                });
        return head;
    }

    private static long key(int x, int y, int z) {
        return ((long) x << 40) ^ ((long) y << 20) ^ z;
    }

    @Test
    void completeStructureIsRitual() {
        assertTrue(listener.isRitualStructure(headBlockWith(Map.of())));
    }

    @Test
    void missingCornerFlowerIsNotRitual() {
        assertFalse(listener.isRitualStructure(headBlockWith(Map.of("9,64,9", Material.AIR))));
    }

    @Test
    void wrongOreIsNotRitual() {
        assertFalse(listener.isRitualStructure(headBlockWith(Map.of("10,63,10", Material.DIRT))));
    }

    @Test
    void missingFenceIsNotRitual() {
        assertFalse(listener.isRitualStructure(headBlockWith(Map.of("10,64,10", Material.AIR))));
    }

    @Test
    void wrongStairIsNotRitual() {
        assertFalse(listener.isRitualStructure(headBlockWith(Map.of("10,63,9", Material.STONE))));
    }

    @Test
    void missingPartsListsWhatIsMissing() {
        // Complete structure: nothing missing
        assertTrue(listener.missingStructureParts(headBlockWith(Map.of())).isEmpty());
        // One corner flower removed + stairs replaced with stone
        java.util.List<String> missing = listener.missingStructureParts(
                headBlockWith(Map.of("9,64,9", Material.AIR, "10,63,9", Material.STONE)));
        assertTrue(missing.contains("flowers on the corners"), missing.toString());
        assertTrue(missing.contains("stair edges"), missing.toString());
        assertFalse(missing.contains("soul sand corners"), missing.toString());
    }
}
