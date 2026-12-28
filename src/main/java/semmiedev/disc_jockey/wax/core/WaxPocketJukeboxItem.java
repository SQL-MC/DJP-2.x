package semmiedev.disc_jockey.wax.core;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class WaxPocketJukeboxItem extends Item {
    public WaxPocketJukeboxItem(Item.Properties props) { super(props); }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide()) {
            // DJ_263_BAGSERVER: insert/extract on server side so CUSTOM_DATA persists.
            if (player.isShiftKeyDown()) {
                ItemStack bag = player.getItemInHand(hand);
                if (WaxPocketBag.hasDiscInInventory(player)) WaxPocketBag.insert(player, bag);
                else WaxPocketBag.extract(player, bag);
            }
            return InteractionResult.PASS;
        }
        // DJ_263_LOADING: feedback + next-frame heavy work; no static flag, no worker thread, no rebuild loop.
        if (!player.isShiftKeyDown()) {
            try { player.sendSystemMessage(Component.literal("\u5f00\u59cb\u52a0\u8f7d\u2026")); } catch (Throwable ignored) {}
            Minecraft.getInstance().execute(() -> WaxPocketBag.playNext(player, player.getItemInHand(hand)));
        }
        return InteractionResult.SUCCESS;
    }
}