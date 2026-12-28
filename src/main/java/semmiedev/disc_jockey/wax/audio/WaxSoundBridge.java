package semmiedev.disc_jockey.wax.audio;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

/** DJ_264_SOUND: forLocalAmbience is relative-to-listener (follows player); forUI is fixed at world origin. */
public final class WaxSoundBridge {
  private WaxSoundBridge() {}
  public static SimpleSoundInstance forUI(Holder<SoundEvent> holder, float pitch, float volume) {
    try {
      return SimpleSoundInstance.forLocalAmbience(holder.value(), pitch, volume);
    } catch (Throwable ignored) {}
    return SimpleSoundInstance.forUI(holder, pitch, volume);
  }
}