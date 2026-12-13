package com.rserene.chosen.server.api.internal.util;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public class ValueUtil {
   public static byte[] uuidToBytes(UUID uuid) {
      byte[] uuidBytes = new byte[16];
      ByteBuffer.wrap(uuidBytes).order(ByteOrder.BIG_ENDIAN).putLong(uuid.getMostSignificantBits()).putLong(uuid.getLeastSignificantBits());
      return uuidBytes;
   }

   public static UUID bytesToUuid(byte[] bytes) {
      if (bytes.length != 16) {
         return null;
      }

      int i = 0;
      long msl = 0L;

      while (i < 8) {
         msl = msl << 8 | bytes[i] & 0xFF;
         i++;
      }

      long lsl = 0L;

      while (i < 16) {
         lsl = lsl << 8 | bytes[i] & 0xFF;
         i++;
      }

      return new UUID(msl, lsl);
   }

   public static UUID getUuidOrNull(String uuid) {
      try {
         return UUID.fromString(uuid.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
      } catch (Exception e) {
         return null;
      }
   }

   public static boolean isEmpty(String str) {
      return str == null || str.length() == 0;
   }

   public static String transPapi(String s, Pair<?, ?>... pairs) {
      for (int i = 0; i < pairs.length; i++) {
         s = s.replace("{" + pairs[i].getValue1() + "}", pairs[i].getValue2() + "");
         s = s.replace("{" + i + "}", pairs[i].getValue2() + "");
      }

      return s;
   }

   public static String transPapi(String s, List<Pair<?, ?>> pairs) {
      for (int i = 0; i < pairs.size(); i++) {
         s = s.replace("{" + pairs.get(i).getValue1() + "}", pairs.get(i).getValue2().toString());
         s = s.replace("{" + i + "}", pairs.get(i).getValue2().toString());
      }

      return s;
   }
}
