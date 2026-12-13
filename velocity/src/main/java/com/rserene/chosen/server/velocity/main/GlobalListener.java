package com.rserene.chosen.server.velocity.main;

import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.rserene.chosen.server.api.internal.handle.HandlerAPI;
import com.rserene.chosen.server.api.internal.main.RSLVCoreAPI;
import com.rserene.chosen.server.api.internal.util.Pair;
import com.rserene.chosen.server.api.profile.GameProfile;
import com.rserene.chosen.server.velocity.impl.VelocityPlayer;
import net.kyori.adventure.text.Component;

public class GlobalListener {
   private final RSLV plugin;

   public GlobalListener(RSLV plugin) {
      this.plugin = plugin;
   }

   public void register() {
      this.plugin.getServer().getEventManager().register(this.plugin, this);
   }

   @Subscribe(order = PostOrder.FIRST)
   public void onPlayerJoin(LoginEvent event) {
      HandlerAPI playerHandler = this.plugin.getRSLVCoreAPI().getPlayerHandler();
      String kickMessage = playerHandler.pushPlayerJoinGame(event.getPlayer().getUniqueId(), event.getPlayer().getUsername());
      if (kickMessage != null) {
         event.getPlayer().disconnect(Component.text(kickMessage));
         return;
      }

      this.installChatSessionGuard(event);
      playerHandler.callPlayerJoinGame(new VelocityPlayer(event.getPlayer()));
   }

   @Subscribe(order = PostOrder.FIRST)
   public void onDisconnect(DisconnectEvent event) {
      this.plugin.getRSLVCoreAPI().getPlayerHandler().pushPlayerQuitGame(event.getPlayer().getUniqueId());
   }

   /** 外置登录玩家的 profile key 不被后端信任，需要在代理侧丢掉它的聊天会话公钥包。 */
   private void installChatSessionGuard(LoginEvent event) {
      RSLVCoreAPI core = this.plugin.getRSLVCoreAPI();
      if (!core.isStripThirdPartyProfileKey()) {
         return;
      }

      Pair<GameProfile, Integer> profile = core.getPlayerHandler().getPlayerOnlineProfile(event.getPlayer().getUniqueId());
      if (profile == null || core.isOfficialService(profile.getValue2())) {
         return;
      }

      ChatSessionGuard.install(event.getPlayer());
   }
}
