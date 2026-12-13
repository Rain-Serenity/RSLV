package com.rserene.chosen.server.core.handle;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.handle.HandlerAPI;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.plugin.IPlayer;
import com.rserene.chosen.server.api.internal.util.Pair;
import com.rserene.chosen.server.api.profile.GameProfile;
import com.rserene.chosen.server.core.configuration.service.BaseServiceConfig;
import com.rserene.chosen.server.core.main.RSLVCore;

/**
 * 记录"已通过 RSLV 鉴权的玩家"，并负责进入服务器时的校验与欢迎消息。
 */
public class PlayerHandler implements HandlerAPI {
   private final RSLVCore core;
   private final Map<UUID, PlayerHandler.Entry> cache = new ConcurrentHashMap<>();
   private final Map<UUID, PlayerHandler.Entry> loginCache = new ConcurrentHashMap<>();

   public PlayerHandler(RSLVCore core) {
      this.core = core;
   }

   /** 鉴权通过后调用：玩家尚未真正进入服务器，先暂存。 */
   public void recordLogin(UUID inGameUUID, GameProfile onlineProfile, BaseServiceConfig serviceConfig) {
      this.loginCache.put(inGameUUID, new PlayerHandler.Entry(onlineProfile, serviceConfig, System.currentTimeMillis()));
   }

   @Override
   public String pushPlayerJoinGame(UUID inGameUUID, String username) {
      PlayerHandler.Entry entry = this.loginCache.remove(inGameUUID);
      if (entry == null) {
         if (this.core.getPluginConfig().isForceUseLogin()) {
            return this.core.getLanguageHandler().getMessage("auth_handler_need_use_login");
         }

         LoggerProvider.getLogger()
            .warn(String.format("The player with in game UUID %s and name %s did not log in through RSLV.", inGameUUID, username));
         return null;
      }

      long elapsed = System.currentTimeMillis() - entry.signTimeMillis;
      if (elapsed > 5000L) {
         LoggerProvider.getLogger()
            .warn(String.format("The player %s(%s) took %d ms between verification and login, is it the same person?", username, inGameUUID, elapsed));
      }

      this.cache.put(inGameUUID, entry);
      return null;
   }

   @Override
   public void pushPlayerQuitGame(UUID inGameUUID) {
      this.cache.remove(inGameUUID);
      this.loginCache.remove(inGameUUID);
   }

   @Override
   public void callPlayerJoinGame(IPlayer player) {
      if (!this.core.getPluginConfig().isWelcomeMsg()) {
         return;
      }

      this.core.getPlugin().getRunServer().getScheduler().submitAsync(
         () -> {
            Pair<GameProfile, Integer> pair = this.getPlayerOnlineProfile(player.getUniqueId());
            if (pair == null) {
               player.sendMessagePL(
                  this.core
                     .getLanguageHandler()
                     .getMessage("welcome_msg_to_unknown", new Pair("profile_name", player.getName()), new Pair("profile_uuid", player.getName()))
               );
               return;
            }

            BaseServiceConfig serviceConfig = this.core.getPluginConfig().getServiceIdMap().get(pair.getValue2());
            player.sendMessagePL(
               this.core
                  .getLanguageHandler()
                  .getMessage(
                     "welcome_msg",
                     new Pair("online_name", pair.getValue1().getName()),
                     new Pair("online_uuid", pair.getValue1().getId()),
                     new Pair("service_name", serviceConfig == null ? "?" : serviceConfig.getName()),
                     new Pair("service_id", pair.getValue2()),
                     new Pair("profile_name", player.getName()),
                     new Pair("profile_uuid", player.getUniqueId())
                  )
            );
         },
         3000L
      );
   }

   @Override
   public Pair<GameProfile, Integer> getPlayerOnlineProfile(UUID inGameUUID) {
      PlayerHandler.Entry entry = this.cache.get(inGameUUID);
      return entry == null ? null : new Pair<>(entry.onlineProfile, entry.serviceConfig.getId());
   }

   public static class Entry {
      private final GameProfile onlineProfile;
      private final BaseServiceConfig serviceConfig;
      private final long signTimeMillis;

      public Entry(GameProfile onlineProfile, BaseServiceConfig serviceConfig, long signTimeMillis) {
         this.onlineProfile = onlineProfile;
         this.serviceConfig = serviceConfig;
         this.signTimeMillis = signTimeMillis;
      }

      @Generated
      public GameProfile getOnlineProfile() {
         return this.onlineProfile;
      }

      @Generated
      public BaseServiceConfig getServiceConfig() {
         return this.serviceConfig;
      }

      @Override
      public boolean equals(Object o) {
         if (this == o) {
            return true;
         }

         if (!(o instanceof PlayerHandler.Entry other)) {
            return false;
         }

         return this.signTimeMillis == other.signTimeMillis
            && Objects.equals(this.onlineProfile, other.onlineProfile)
            && Objects.equals(this.serviceConfig, other.serviceConfig);
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.onlineProfile, this.serviceConfig, this.signTimeMillis);
      }
   }
}
