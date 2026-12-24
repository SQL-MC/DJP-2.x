package semmiedev.disc_jockey.wax.net;

import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 选择 / 一键加入全部原版 music_disc_* 唱片物品: 放进唱片机才响, 可保存, 不直接播音效. */
public record WaxVanillaRequest(String songId) implements CustomPacketPayload {
    public static final Type<WaxVanillaRequest> ID =
        new Type<>(Identifier.fromNamespaceAndPath("disc_jockey", "wax_vanilla"));

    public static final String[] DISCS = {
        "music_disc_13", "music_disc_cat", "music_disc_blocks", "music_disc_chirp",
        "music_disc_far", "music_disc_mall", "music_disc_mellohi", "music_disc_stal",
        "music_disc_strad", "music_disc_ward", "music_disc_11", "music_disc_wait",
        "music_disc_otherside", "music_disc_5", "music_disc_pigstep",
        "music_disc_relic", "music_disc_creator"
    };

    public static final StreamCodec<ByteBuf, WaxVanillaRequest> CODEC = new StreamCodec<ByteBuf, WaxVanillaRequest>() {
        @Override public void encode(ByteBuf buffer, WaxVanillaRequest signal) {
            byte[] b = signal.songId().getBytes(StandardCharsets.UTF_8);
            buffer.writeInt(b.length);
            buffer.writeBytes(b);
        }
        @Override public WaxVanillaRequest decode(ByteBuf buffer) {
            int n = buffer.readInt();
            if (n < 0 || n > 1024) n = 0;
            byte[] b = new byte[n];
            buffer.readBytes(b);
            return new WaxVanillaRequest(new String(b, StandardCharsets.UTF_8));
        }
    };

    private static boolean give(ServerPlayNetworking.Context context, String name) {
        Item item = BuiltInRegistries.ITEM.get(Identifier.fromNamespaceAndPath("minecraft", name))
            .map(r -> r.value())
            .orElse(null);
        if (item == null) return false;
        context.player().getInventory().add(new ItemStack(item));
        return true;
    }

    /** 选中单个原版唱片: 把手上的白唱片直接换成该唱片, 不再塞背包空位. */
    private static boolean replaceInHand(ServerPlayNetworking.Context context, String name) {
        Item item = BuiltInRegistries.ITEM.get(Identifier.fromNamespaceAndPath("minecraft", name))
            .map(r -> r.value())
            .orElse(null);
        if (item == null) return false;
        ItemStack stack = new ItemStack(item);
        try {
            net.minecraft.world.entity.player.Player p = context.player();
            for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
                ItemStack held = p.getItemInHand(hand);
                if (held != null && !held.isEmpty()
                    && held.getItem() == semmiedev.disc_jockey.wax.core.WaxRegistry.BLANK_DISC) {
                    p.setItemInHand(hand, stack);
                    context.player().sendSystemMessage(Component.literal("[Wax] replaced blank disc in hand: " + name), false);
                    return true;
                }
            }
            p.setItemInHand(p.getUsedItemHand(), stack);
            context.player().sendSystemMessage(Component.literal("[Wax] replaced in used hand: " + name), false);
            return true;
        } catch (Throwable ignored) {
            context.player().getInventory().add(stack);
            return true;
        }
    }

    public static void receive(WaxVanillaRequest payload, ServerPlayNetworking.Context context) {
        int given = 0;
        String id = payload.songId();
        if (id == null || id.isEmpty()) id = "*";
        if (id.equals("*")) {
            try {
                Object reg = BuiltInRegistries.ITEM;
                for (java.lang.reflect.Method mm : reg.getClass().getMethods()) {
                    if (mm.getParameterCount() != 0 || !java.util.Set.class.isAssignableFrom(mm.getReturnType())) continue;
                    Object set = mm.invoke(reg);
                    if (!(set instanceof java.util.Set<?>)) continue;
                    for (Object k : (java.util.Set<?>) set) {
                        String v = k == null ? "" : k.toString();
                        String p = v.contains(":") ? v.substring(v.indexOf(':') + 1) : v;
                        if (!p.startsWith("music_disc_")) continue;
                        if (give(context, p)) given++;
                    }
                }
            } catch (Throwable ignored) {}
            if (given == 0) { for (String name : DISCS) { if (give(context, name)) given++; } }
        } else {
            if (replaceInHand(context, id)) given++;
        }
        context.player().sendSystemMessage(Component.literal("[Wax] vanilla discs given: " + given), false);
    }

    /** 保留挂接签名, 但不再驱动任何音效播放: 彻底停掉"随机播原版歌曲". */
    public static void tick(MinecraftServer server) {
    }

    @Override public Type<? extends CustomPacketPayload> type() { return ID; }
}