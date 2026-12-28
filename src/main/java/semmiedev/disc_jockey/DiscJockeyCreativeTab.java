package semmiedev.disc_jockey;

import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

public final class DiscJockeyCreativeTab {

    public static final ResourceKey<CreativeModeTab> KEY = ResourceKey.create(
            BuiltInRegistries.CREATIVE_MODE_TAB.key(),
            Identifier.fromNamespaceAndPath("disc_jockey", "dj_tab"));

    
    public static final CreativeModeTab TAB = Registry.register(
            BuiltInRegistries.CREATIVE_MODE_TAB, KEY,
            FabricCreativeModeTab.builder()
                    .title(Component.translatable("creativeTab.disc_jockey"))
                    .icon(() -> (semmiedev.disc_jockey.Main.config != null && semmiedev.disc_jockey.Main.config.enableJukeboxProjectorItem && JukeboxProjectorItem.INSTANCE != null) ? new ItemStack(JukeboxProjectorItem.INSTANCE) : ItemStack.EMPTY)
                    .displayItems((params, output) -> {
                            if (semmiedev.disc_jockey.Main.config == null || !semmiedev.disc_jockey.Main.config.enableJukeboxProjectorItem) return;
                            if (JukeboxProjectorItem.INSTANCE != null) output.accept(JukeboxProjectorItem.INSTANCE);
            if (semmiedev.disc_jockey.Main.POCKET_JUKEBOX != null) output.accept(semmiedev.disc_jockey.Main.POCKET_JUKEBOX);
                            for (Object it : semmiedev.disc_jockey.Main.djCustomDiscItems()) if (it != null) output.accept((net.minecraft.world.level.ItemLike) it);
                        })
                    .build());

    
    public static void register() {
        CreativeModeTab _ = TAB; 
        System.out.println("[Disc Jockey] 创造页Tab已注册, INSTANCE=" + JukeboxProjectorItem.INSTANCE);
    }

    private DiscJockeyCreativeTab() {}
}