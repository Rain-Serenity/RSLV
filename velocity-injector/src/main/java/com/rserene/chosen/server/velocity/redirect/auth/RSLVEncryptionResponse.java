package com.rserene.chosen.server.velocity.injector.redirect.auth;

import com.velocitypowered.proxy.connection.MinecraftSessionHandler;
import com.velocitypowered.proxy.connection.client.InitialLoginSessionHandler;
import com.velocitypowered.proxy.protocol.packet.EncryptionResponsePacket;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.main.RSLVCoreAPI;
import com.rserene.chosen.server.api.internal.util.Pair;
import com.rserene.chosen.server.velocity.injector.handler.RSLVInitialLoginSessionHandler;
import net.kyori.adventure.text.Component;

public class RSLVEncryptionResponse extends EncryptionResponsePacket {
   private final RSLVCoreAPI RSLVCoreAPI;

   public boolean handle(MinecraftSessionHandler handler) {
      if (!(handler instanceof InitialLoginSessionHandler)) {
         return super.handle(handler);
      }

      RSLVInitialLoginSessionHandler RSLVInitialLoginSessionHandler = new RSLVInitialLoginSessionHandler(
         (InitialLoginSessionHandler)handler, this.RSLVCoreAPI
      );

      try {
         RSLVInitialLoginSessionHandler.handle(this);
      } catch (Throwable e) {
         if (RSLVInitialLoginSessionHandler.isEncrypted()) {
            RSLVInitialLoginSessionHandler.getInbound()
               .disconnect(Component.text(this.RSLVCoreAPI.getLanguageHandler().getMessage("auth_error", new Pair[0])));
         }

         RSLVInitialLoginSessionHandler.getMcConnection().close(true);
         LoggerProvider.getLogger().error("An exception occurred while processing a login request.", e);
      }

      return true;
   }

   @Generated
   public RSLVEncryptionResponse(RSLVCoreAPI RSLVCoreAPI) {
      this.RSLVCoreAPI = RSLVCoreAPI;
   }
}
