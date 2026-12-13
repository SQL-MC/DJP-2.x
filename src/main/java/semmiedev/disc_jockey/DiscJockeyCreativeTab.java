package semmiedev.disc_jockey;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


public final class DiscJockeyCreativeTab {
    private static final Logger LOGGER = LoggerFactory.getLogger("Disc Jockey/DiscJockeyCreativeTab");

    public static final ResourceKey<CreativeModeTab> KEY = ResourceKey.create(
            BuiltInRegistries.CREATIVE_MODE_TAB.key(),
            Identifier.fromNamespaceAndPath("disc_jockey", "dj_tab"));

    
    public static CreativeModeTab TAB() {
        return Main.DJ_TAB.get();
    }

    public static void register() {
        
        LOGGER.info("[Disc Jockey] 创造页Tab已由 DeferredRegister 注册, INSTANCE=" + JukeboxProjectorItem.INSTANCE);
    }

    private DiscJockeyCreativeTab() {}
}
