package world.bentobox.boxed.workshop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.bukkit.block.BlockFace;
import org.bukkit.block.sign.Side;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import world.bentobox.bentobox.blueprints.Blueprint;
import world.bentobox.bentobox.blueprints.dataobjects.BlueprintBlock;
import world.bentobox.boxed.CommonTestSetup;
import world.bentobox.boxed.areas.BoxHeight;
import world.bentobox.boxed.workshop.Workshop.Starter;

/**
 * Tests the starter that is made on the spot.
 */
class StarterMakerTest extends CommonTestSetup {

    @Test
    void testFacingIsTheNearestCompassPoint() {
        assertEquals("SOUTH", StarterMaker.facing(0F));
        assertEquals("WEST", StarterMaker.facing(92F));
        assertEquals("NORTH", StarterMaker.facing(-179F));
        assertEquals("EAST", StarterMaker.facing(-88F));
        assertEquals("SOUTH", StarterMaker.facing(350F));
        assertEquals(BlockFace.NORTH, StarterMaker.face("nonsense"));
    }

    @Test
    void testKit() {
        assertEquals(List.of("book"), StarterMaker.kit(true));
        assertTrue(StarterMaker.kit(false).contains("oak_sapling:2"));
    }

    @Test
    void testTheSignIsWhereThePlayerStoodMeasuredFromTheOrigin() {
        Starter starter = new Starter(110, 70, -45, "EAST", true, false, 111, 70, -45, List.of());
        Blueprint bp = StarterMaker.build("meadow_start", starter, 100, 68, -40);
        assertEquals("meadow_start", bp.getName());
        // The place of the bedrock is named, so BentoBox adds none, but there is no block there
        assertEquals(new Vector(0, 0, 0), bp.getBedrock());
        assertTrue(bp.getBlocks().values().stream().noneMatch(b -> b.getBlockData().contains("bedrock")));
        assertEquals(new Vector(10, 2, -5), BoxHeight.getSpawnSign(bp));
        // No chest was asked for
        assertTrue(bp.getBlocks().isEmpty());
        // The player looks east, so the sign faces west
        BlueprintBlock sign = bp.getAttached().get(new Vector(10, 2, -5));
        assertTrue(sign.getBlockData().contains("rotation=4"), sign.getBlockData());
        assertEquals("[spawn_here]", sign.getSignLines(Side.FRONT).get(0));
    }

    @Test
    void testTheChestIsInFrontAndOpensTowardsThePlayer() {
        Starter starter = new Starter(0, 64, 0, "NORTH", true, true, 0, 65, -1, List.of());
        Blueprint bp = StarterMaker.build("x", starter, 0, 64, 0);
        BlueprintBlock chest = bp.getBlocks().get(new Vector(0, 1, -1));
        assertTrue(chest.getBlockData().contains("facing=south"), chest.getBlockData());
    }

    @Test
    void testSavedStartersWithoutAnOriginAreGivenOne(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir)
            throws java.io.IOException {
        java.nio.file.Path old = dir.resolve("hills_start.blueprint");
        java.nio.file.Files.writeString(old,
                "{\"name\":\"hills_start\",\"attached\":[[[0.0,0.0,0.0],{\"blockData\":\"minecraft:oak_sign\"}]],"
                        + "\"xSize\":1,\"ySize\":1,\"zSize\":1,\"sink\":false}");
        // One that was copied by hand has its bedrock, and a bigger one is not a starter
        String built = "{\"name\":\"island\",\"xSize\":1,\"ySize\":1,\"zSize\":1,\"bedrock\":[2.0,3.0,4.0]}";
        java.nio.file.Files.writeString(dir.resolve("island.blueprint"), built);
        String big = "{\"name\":\"big\",\"xSize\":5,\"ySize\":1,\"zSize\":1}";
        java.nio.file.Files.writeString(dir.resolve("big.blueprint"), big);
        java.nio.file.Files.writeString(dir.resolve("broken.blueprint"), "{not json");
        java.nio.file.Files.writeString(dir.resolve("hills.json"), "{\"xSize\":1,\"ySize\":1,\"zSize\":1}");

        java.util.List<String> errors = new java.util.ArrayList<>();
        assertEquals(java.util.List.of("hills_start.blueprint"), StarterMaker.repair(dir.toFile(), errors::add));
        assertEquals(1, errors.size());
        com.google.gson.JsonObject fixed = com.google.gson.JsonParser
                .parseString(java.nio.file.Files.readString(old)).getAsJsonObject();
        assertEquals("[0.0,0.0,0.0]", fixed.get("bedrock").toString());
        assertEquals("hills_start", fixed.get("name").getAsString());
        assertEquals(1, fixed.getAsJsonArray("attached").size());
        assertEquals(built, java.nio.file.Files.readString(dir.resolve("island.blueprint")));
        assertEquals(big, java.nio.file.Files.readString(dir.resolve("big.blueprint")));
        // Nothing is left to do the second time
        assertTrue(StarterMaker.repair(dir.toFile(), errors::add).isEmpty());
        assertTrue(StarterMaker.repair(dir.resolve("nowhere").toFile(), errors::add).isEmpty());
    }

    @Test
    void testWhatCanGoInTheChest() {
        assertTrue(StarterMaker.isKitEntry("book"));
        assertTrue(StarterMaker.isKitEntry("oak_sapling:2"));
        assertTrue(StarterMaker.isKitEntry("bread"));
        assertTrue(StarterMaker.isKitEntry("bread:lots"));
        org.junit.jupiter.api.Assertions.assertFalse(StarterMaker.isKitEntry("sappling"));
        org.junit.jupiter.api.Assertions.assertFalse(StarterMaker.isKitEntry("water"));
    }

    @Test
    void testALongKitFillsTheRestOfTheChest() {
        java.util.List<String> kit = new java.util.ArrayList<>(java.util.List.of("book"));
        kit.addAll(java.util.Collections.nCopies(26, "bread:99"));
        Blueprint bp = StarterMaker.build("s", new Workshop.Starter(0, 70, 0, "NORTH", true, true, 0, 70, -1, kit),
                0, 70, 0);
        java.util.Map<Integer, org.bukkit.inventory.ItemStack> inventory = bp.getBlocks().values().iterator().next()
                .getInventory();
        assertEquals(27, inventory.size());
        assertEquals(org.bukkit.Material.WRITTEN_BOOK, inventory.get(13).getType());
        // No more than a stack
        assertEquals(64, inventory.get(0).getAmount());
    }
}
