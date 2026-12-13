package com.rserene.chosen.server.velocity.injector;

import com.velocitypowered.proxy.protocol.StateRegistry;
import com.velocitypowered.proxy.protocol.StateRegistry.PacketRegistry;
import com.velocitypowered.proxy.protocol.StateRegistry.PacketRegistry.ProtocolRegistry;
import com.velocitypowered.proxy.protocol.packet.EncryptionResponsePacket;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Supplier;
import com.rserene.chosen.server.api.internal.injector.Injector;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.main.RSLVCoreAPI;

/**
 * 把登录阶段（StateRegistry.LOGIN）服务端的 EncryptionResponsePacket 换成 RSLV 的实现。
 *
 * <p>只改包注册表里的 {@code packetIdToSupplier}，对所有协议版本生效，
 * 因此新客户端版本（例如 MC 26.4）不需要额外维护任何包 ID 映射。
 */
public final class LoginPacketInjector implements Injector {
   private static volatile LoginBridge bridge;

   public static LoginBridge bridge() {
      return bridge;
   }

   @Override
   public void inject(RSLVCoreAPI core) throws Throwable {
      LoginBridge loginBridge = new LoginBridge(core);
      loginBridge.initialize();
      bridge = loginBridge;

      Field serverboundField = StateRegistry.class.getDeclaredField("serverbound");
      serverboundField.setAccessible(true);
      PacketRegistry serverbound = (PacketRegistry)serverboundField.get(StateRegistry.LOGIN);

      Field versionsField = PacketRegistry.class.getDeclaredField("versions");
      versionsField.setAccessible(true);
      Field suppliersField = ProtocolRegistry.class.getDeclaredField("packetIdToSupplier");
      suppliersField.setAccessible(true);

      int redirected = 0;
      for (Object protocolRegistry : ((Map<?, ?>)versionsField.get(serverbound)).values()) {
         Map<?, ?> packetIdToSupplier = (Map<?, ?>)suppliersField.get(protocolRegistry);

         for (Entry<?, ?> entry : packetIdToSupplier.entrySet()) {
            Class<?> packetClass;
            try {
               packetClass = ((Supplier<?>)entry.getValue()).get().getClass();
            } catch (Throwable t) {
               // 某些包的 Supplier 可能无法直接实例化，跳过即可，不能影响登录。
               continue;
            }

            if (packetClass == EncryptionResponsePacket.class) {
               ((Entry<Object, Object>)entry).setValue((Supplier<?>)() -> new InterceptedEncryptionResponse());
               redirected++;
            }
         }
      }

      if (redirected == 0) {
         LoggerProvider.getLogger().error("No EncryptionResponsePacket registration was redirected, RSLV will not take over the login.");
      } else {
         LoggerProvider.getLogger().debug("Redirected " + redirected + " EncryptionResponsePacket registration(s).");
      }
   }
}
