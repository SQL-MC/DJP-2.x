package semmiedev.disc_jockey;





public final class DjSoundCompat {
    private DjSoundCompat() {}

    @SuppressWarnings("unchecked")
    private static <T> net.minecraft.core.Holder<T> holder(Object raw) {
        if (raw instanceof net.minecraft.core.Holder<?>) return (net.minecraft.core.Holder<T>) raw;
        return net.minecraft.core.Holder.direct((T) raw);
    }

    public static net.minecraft.client.resources.sounds.SimpleSoundInstance forUI(Object raw) {
        return forUI(raw, 1.0f, 1.0f);
    }

    public static net.minecraft.client.resources.sounds.SimpleSoundInstance forUI(Object raw, float pitch) {
        return forUI(raw, pitch, 1.0f);
    }

    public static net.minecraft.client.resources.sounds.SimpleSoundInstance forUI(Object raw, float pitch, float volume) {
        return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                DjSoundCompat.<net.minecraft.sounds.SoundEvent>holder(raw), pitch, volume);
    }
}