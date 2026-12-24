package semmiedev.disc_jockey.wax.audio;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;

public class WaxAudioDecoder {
   public static boolean isWav(byte[] d) {
      return d != null && d.length >= 4 && d[0] == 82 && d[1] == 73 && d[2] == 70 && d[3] == 70;
   }

   public static boolean isOgg(byte[] d) {
      return d != null && d.length >= 4 && d[0] == 79 && d[1] == 103 && d[2] == 103 && d[3] == 83;
   }

   public static boolean isMp3(byte[] d) {
      if (d == null || d.length < 4) {
         return false;
      } else {
         return d[0] == 73 && d[1] == 68 && d[2] == 51 ? true : (d[0] & 255) == 255 && (d[1] & 224) == 224;
      }
   }

   public static boolean isSupported(byte[] d) {
      if (WaxNbsBridge.hasMagic(d)) return true;
        if (WaxVanillaPlay.hasMagic(d)) return true;
        return isWav(d) || isMp3(d) || isOgg(d);
   }

   public static WaxAudioDecoder.DecodedAudio decode(byte[] data) {
      if (data == null || data.length < 4) {
         return null;
      } else if (isWav(data)) {
         return decodeWav(data);
      } else if (isMp3(data)) {
         return decodeMp3(data);
      } else {
         return isOgg(data) ? decodeOgg(data) : null;
      }
   }

   private static WaxAudioDecoder.DecodedAudio decodeWav(byte[] data) {
      WaxAudioDecoder.WavInfo info = parseWav(data);
      if (info == null) {
         return null;
      }

      byte[] pcm = Arrays.copyOfRange(data, info.dataOffset(), info.dataOffset() + info.dataLength());
      return new WaxAudioDecoder.DecodedAudio(info.channels(), info.sampleRate(), pcm);
   }

   private static WaxAudioDecoder.DecodedAudio decodeMp3(byte[] data) {
      try {
         Bitstream bitstream = new Bitstream(new ByteArrayInputStream(data));
         Decoder decoder = new Decoder();
         ByteArrayOutputStream pcm = new ByteArrayOutputStream(1048576);
         int channels = 0;
         int sampleRate = 0;

         while (true) {
            Header frame = bitstream.readFrame();
            if (frame == null) {
               bitstream.close();
               return channels != 0 && sampleRate != 0 ? new WaxAudioDecoder.DecodedAudio(channels, sampleRate, pcm.toByteArray()) : null;
            }

            try {
               SampleBuffer output = (SampleBuffer)decoder.decodeFrame(frame, bitstream);
               short[] samples = output.getBuffer();
               int n = output.getBufferLength();
               channels = output.getChannelCount();
               sampleRate = output.getSampleFrequency();

               for (int i = 0; i < n; i++) {
                  short s = samples[i];
                  pcm.write(s & 255);
                  pcm.write(s >> 8 & 0xFF);
               }
            } finally {
               bitstream.closeFrame();
            }
         }
      } catch (Exception e) {
         return null;
      }
   }

   private static WaxAudioDecoder.DecodedAudio decodeOgg(byte[] data) {
      MemoryStack stack = MemoryStack.stackPush();

      Object var13;
      label50: {
         WaxAudioDecoder.DecodedAudio var14;
         try {
            IntBuffer ch = stack.mallocInt(1);
            IntBuffer sr = stack.mallocInt(1);
            ByteBuffer buf = ByteBuffer.allocateDirect(data.length);
            buf.put(data);
            buf.flip();
            ShortBuffer sb = STBVorbis.stb_vorbis_decode_memory(buf, ch, sr);
            if (sb == null) {
               var13 = null;
               break label50;
            }

            int channels = ch.get(0);
            int sampleRate = sr.get(0);
            byte[] pcm = new byte[sb.remaining() * 2];

            for (int i = 0; sb.hasRemaining(); i += 2) {
               short s = sb.get();
               pcm[i] = (byte)(s & 0xFF);
               pcm[i + 1] = (byte)(s >> 8 & 0xFF);
            }

            var14 = new WaxAudioDecoder.DecodedAudio(channels, sampleRate, pcm);
         } catch (Throwable var12) {
            if (stack != null) {
               try {
                  stack.close();
               } catch (Throwable var11) {
                  var12.addSuppressed(var11);
               }
            }

            throw var12;
         }

         if (stack != null) {
            stack.close();
         }

         return var14;
      }

      if (stack != null) {
         stack.close();
      }

      return (WaxAudioDecoder.DecodedAudio)var13;
   }

   public static WaxAudioDecoder.WavInfo parseWav(byte[] wav) {
      if (isWav(wav) && wav.length >= 12) {
         ByteBuffer buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
         int pos = 12;
         int channels = -1;
         int sampleRate = -1;
         int dataOffset = -1;
         int dataLength = -1;

         while (pos + 8 <= wav.length) {
            String chunkId = new String(wav, pos, 4, StandardCharsets.US_ASCII);
            int chunkSize = buf.getInt(pos + 4);
            if (chunkSize < 0 || pos + 8 + chunkSize > wav.length) {
               return null;
            }

            if (chunkId.equals("fmt ")) {
               if (chunkSize < 16) {
                  return null;
               }

               int audioFormat = buf.getShort(pos + 8) & '\uffff';
               if (audioFormat != 1) {
                  return null;
               }

               channels = buf.getShort(pos + 10) & '\uffff';
               sampleRate = buf.getInt(pos + 12);
            } else if (chunkId.equals("data")) {
               dataOffset = pos + 8;
               dataLength = chunkSize;
               break;
            }

            pos += 8 + chunkSize + (chunkSize & 1);
         }

         return channels >= 0 && sampleRate >= 0 && dataOffset >= 0
            ? new WaxAudioDecoder.WavInfo(channels, sampleRate, dataOffset, Math.min(dataLength, wav.length - dataOffset))
            : null;
      } else {
         return null;
      }
   }

   public record DecodedAudio(int channels, int sampleRate, byte[] pcm) {
   }

   public record WavInfo(int channels, int sampleRate, int dataOffset, int dataLength) {
   }
}
