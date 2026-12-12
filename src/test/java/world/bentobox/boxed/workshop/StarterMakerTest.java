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
        // The book alone, in the middle
        assertEquals(java.util.Set.of(13), StarterMaker.kit(true).keySet());
        assertEquals("written_book", StarterMaker.describe(StarterMaker.kit(true)));
        assertEquals("oak_sapling x2, written_book, bone_meal x4", StarterMaker.describe(StarterMaker.kit(false)));
        assertEquals("", StarterMaker.describe(java.util.Map.of()));
    }

    @Test
    void testTheSignIsWhereThePlayerStoodMeasuredFromTheOrigin() {
        Starter starter = new Starter(110, 70, -45, "EAST", true, false, 111, 70, -45, java.util.Map.of());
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
        Starter starter = new Starter(0, 64, 0, "NORTH", true, true, 0, 65, -1, java.util.Map.of());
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
    void testNamesThatAreNotItemsAreLeftOut() {
        assertEquals(java.util.Set.of(13, 12, 14),
                StarterMaker.inventory(List.of("book", "sappling", "oak_sapling:2", "water", "bread:lots")).keySet());
    }

    @Test
    void testTheChestHoldsWhatWasPutInItWhereItWasPut() {
        org.bukkit.inventory.ItemStack bread = new org.bukkit.inventory.ItemStack(org.bukkit.Material.BREAD, 3);
        org.bukkit.inventory.ItemStack sword = new org.bukkit.inventory.ItemStack(org.bukkit.Material.IRON_SWORD);
        java.util.Map<Integer, org.bukkit.inventory.ItemStack> items = java.util.Map.of(0, bread, 26, sword, 40, bread);
        Blueprint bp = StarterMaker.build("s", new Workshop.Starter(0, 70, 0, "NORTH", true, true, 0, 70, -1, items),
                0, 70, 0);
        java.util.Map<Integer, org.bukkit.inventory.ItemStack> inventory = bp.getBlocks().values().iterator().next()
                .getInventory();
        // A chest has no place 40
        assertEquals(java.util.Set.of(0, 26), inventory.keySet());
        assertEquals(org.bukkit.Material.BREAD, inventory.get(0).getType());
        assertEquals(3, inventory.get(0).getAmount());
        assertEquals(org.bukkit.Material.IRON_SWORD, inventory.get(26).getType());
        // The blueprint has its own copies
        org.junit.jupiter.api.Assertions.assertNotSame(bread, inventory.get(0));
    }

    @Test
    void testALongKitFillsTheRestOfTheChest() {
        java.util.List<String> kit = new java.util.ArrayList<>(java.util.List.of("book"));
        kit.addAll(java.util.Collections.nCopies(30, "bread:99"));
        java.util.Map<Integer, org.bukkit.inventory.ItemStack> inventory = StarterMaker.inventory(kit);
        assertEquals(27, inventory.size());
        assertEquals(org.bukkit.Material.WRITTEN_BOOK, inventory.get(13).getType());
        // No more than a stack
        assertEquals(64, inventory.get(0).getAmount());
    }
}
