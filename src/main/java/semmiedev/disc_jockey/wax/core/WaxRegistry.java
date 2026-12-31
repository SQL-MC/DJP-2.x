package semmiedev.disc_jockey.wax.core;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** DJ_264_NEO: Item instances created during RegisterEvent; registerItem(String, Function<Properties,? extends I>). */
public class WaxRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("disc_jockey");

    public static final DeferredItem<WaxBlankDisc> BLANK_DISC =
            ITEMS.registerItem("blank_disc", p -> new WaxBlankDisc(p.stacksTo(1)));
    public static final DeferredItem<WaxWrittenDisc> WRITTEN_DISC =
            ITEMS.registerItem("written_disc", p -> new WaxWrittenDisc(p.stacksTo(1).rarity(Rarity.RARE)));

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        WaxToggle.load();
    }
}
