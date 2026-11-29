package com.bitsson.gensokyou.testkit.scenario;

import com.bitsson.gensokyou.Gensokyou;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.OptionalInt;
import java.util.UUID;

@GameTestHolder("gensokyou_mirror")
@PrefixGameTestTemplate(false)
public final class MirrorSampleGameTests {
    @GameTest(template = "test/offering")
    public static void placeOfferInspectRetrieve(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(3, 2, 3));
        var mirror = BuiltInRegistries.BLOCK.get(Gensokyou.id("chinkon_mirror_sample"));
        boolean[] inspected = { false };
        var p = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "mirror_test")) {
            @Override public OptionalInt openMenu(MenuProvider provider,
                    java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> extraDataWriter) {
                inspected[0] = provider != null && provider.createMenu(1, getInventory(), this) != null;
                return OptionalInt.of(1);
            }
        };
        p.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        p.setPos(pos.getX()+.5,pos.getY(),pos.getZ()-2);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.removeBlock(pos, false);
        level.removeBlock(pos.above(), false);
        var hand = InteractionHand.MAIN_HAND;
        p.setItemInHand(hand, new ItemStack(mirror));
        var ground = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
        p.gameMode.useItemOn(p,level,p.getMainHandItem(),hand,ground);
        test.assertTrue(level.getBlockState(pos).is(mirror) && level.getBlockState(pos.above()).is(mirror), "one placement creates both targets");
        var trayEntity = (com.bitsson.gensokyou.block.entity.ChinkonMirrorSampleBlockEntity) level.getBlockEntity(pos);
        var replica = new com.bitsson.gensokyou.block.entity.ChinkonMirrorSampleBlockEntity(pos, level.getBlockState(pos));
        var registries = level.registryAccess();
        replica.loadWithComponents(trayEntity.saveWithFullMetadata(registries), registries);
        test.assertTrue(replica.getOffering().isEmpty(), "new empty tray survives save and load");
        var tray = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        var glass = new BlockHitResult(Vec3.atCenterOf(pos.above()), Direction.NORTH, pos.above(), false);
        p.setItemInHand(hand,new ItemStack(Items.BOOK,2));
        p.gameMode.useItemOn(p,level,p.getMainHandItem(),hand,tray);
        test.assertValueEqual(p.getMainHandItem().getCount(),1,"tray takes exactly one book");
        replica.loadWithComponents(trayEntity.getUpdateTag(registries), registries);
        test.assertTrue(replica.getOffering().is(Items.BOOK), "tracking client sees book");
        p.gameMode.useItemOn(p,level,p.getMainHandItem(),hand,tray);
        test.assertValueEqual(p.getMainHandItem().getCount(),1,"an occupied tray does not eat another item");
        p.gameMode.useItemOn(p,level,p.getMainHandItem(),hand,glass);
        test.assertTrue(inspected[0] && p.getMainHandItem().getCount()==1,"mirror opens menu even with a book in hand");
        p.setItemInHand(hand,ItemStack.EMPTY);
        p.gameMode.useItemOn(p,level,p.getMainHandItem(),hand,tray);
        test.assertValueEqual(p.getInventory().countItem(Items.BOOK),1,"tray returns the original offering");
        replica.onDataPacket(null, (net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket) trayEntity.getUpdatePacket(), registries);
        test.assertTrue(replica.getOffering().isEmpty(), "empty update packet clears the previously displayed book");
        p.setItemInHand(hand,new ItemStack(Items.DIAMOND));
        p.gameMode.useItemOn(p,level,p.getMainHandItem(),hand,tray);
        level.destroyBlock(pos.above(),false);
        test.assertFalse(level.getBlockState(pos).is(mirror),"breaking mirror clears tray");
        int dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        new net.minecraft.world.phys.AABB(pos).inflate(1), e -> e.getItem().is(Items.DIAMOND))
                .stream().mapToInt(e -> e.getItem().getCount()).sum();
        test.assertValueEqual(dropped,1,"breaking upper half returns the stored item exactly once");
        test.succeed();
    }
}
