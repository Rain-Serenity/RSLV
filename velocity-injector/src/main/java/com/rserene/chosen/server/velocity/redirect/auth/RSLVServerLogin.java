package com.rserene.chosen.server.velocity.injector.redirect.auth;

import com.velocitypowered.proxy.connection.MinecraftSessionHandler;
import com.velocitypowered.proxy.protocol.packet.ServerLoginPacket;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.main.RSLVCoreAPI;

public class RSLVServerLogin extends ServerLoginPacket {
   private final RSLVCoreAPI RSLVCoreAPI;

   public boolean handle(MinecraftSessionHandler handler) {
      return super.handle(handler);
   }

   @Generated
   public RSLVServerLogin(RSLVCoreAPI RSLVCoreAPI) {
      this.RSLVCoreAPI = RSLVCoreAPI;
   }
}
