package com.rserene.chosen.server.velocity.injector;

import com.velocitypowered.proxy.connection.MinecraftSessionHandler;
import com.velocitypowered.proxy.connection.client.InitialLoginSessionHandler;
import com.velocitypowered.proxy.protocol.packet.EncryptionResponsePacket;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;

/**
 * 替换登录阶段的 EncryptionResponsePacket，让 RSLV 接管鉴权。
 */
public final class InterceptedEncryptionResponse extends EncryptionResponsePacket {
   @Override
   public boolean handle(MinecraftSessionHandler handler) {
      LoginBridge bridge = LoginPacketInjector.bridge();
      if (bridge == null || !(handler instanceof InitialLoginSessionHandler)) {
         return super.handle(handler);
      }

      try {
         bridge.handle((InitialLoginSessionHandler)handler, this);
      } catch (Throwable e) {
         LoggerProvider.getLogger().error("An exception occurred while processing a login request.", e);
         bridge.fail((InitialLoginSessionHandler)handler);
      }

      return true;
   }
}
