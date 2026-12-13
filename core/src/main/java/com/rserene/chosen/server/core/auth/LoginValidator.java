package com.rserene.chosen.server.core.auth;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.plugin.IPlayer;
import com.rserene.chosen.server.api.internal.util.Pair;
import com.rserene.chosen.server.api.internal.util.ValueUtil;
import com.rserene.chosen.server.api.profile.GameProfile;
import com.rserene.chosen.server.core.configuration.service.BaseServiceConfig;
import com.rserene.chosen.server.core.database.table.InGameProfileTableV3;
import com.rserene.chosen.server.core.database.table.UserDataTableV3;
import com.rserene.chosen.server.core.main.RSLVCore;

/**
 * 登录校验：用户名正则 -> 同步在线档案数据 -> 分配/找回游戏内档案（名称冲突时自动补数字）。
 */
public class LoginValidator {
   private final RSLVCore core;

   public LoginValidator(RSLVCore core) {
      this.core = core;
   }

   public LoginValidator.Result validate(GameProfile onlineProfile, BaseServiceConfig serviceConfig) throws SQLException {
      String nameAllowedRegular = this.core.getPluginConfig().getNameAllowedRegular();
      if (!ValueUtil.isEmpty(nameAllowedRegular) && !Pattern.matches(nameAllowedRegular, onlineProfile.getName())) {
         return LoginValidator.Result.ofDisallowed(
            this.core
               .getLanguageHandler()
               .getMessage(
                  "auth_validate_failed_username_mismatch",
                  new Pair("name", onlineProfile.getName()),
                  new Pair("regular", nameAllowedRegular)
               )
         );
      }

      boolean onlineNameUpdated = this.syncUserData(onlineProfile, serviceConfig);
      return this.assignInGameProfile(onlineProfile, serviceConfig, onlineNameUpdated);
   }

   /** 首次登录写入在线档案数据，之后只同步改名。 */
   private boolean syncUserData(GameProfile onlineProfile, BaseServiceConfig serviceConfig) throws SQLException {
      UserDataTableV3 userDataTable = this.core.getSqlManager().getUserDataTable();
      UUID onlineUUID = onlineProfile.getId();
      int serviceId = serviceConfig.getId();

      if (!userDataTable.dataExists(onlineUUID, serviceId)) {
         userDataTable.insertNewData(onlineUUID, serviceId, onlineProfile.getName(), null);
         return false;
      }

      String currentName = userDataTable.getOnlineName(onlineUUID, serviceId);
      if (onlineProfile.getName().equals(currentName)) {
         return false;
      }

      userDataTable.setOnlineName(onlineUUID, serviceId, onlineProfile.getName());
      return true;
   }

   private LoginValidator.Result assignInGameProfile(GameProfile onlineProfile, BaseServiceConfig serviceConfig, boolean onlineNameUpdated) throws SQLException {
      UserDataTableV3 userDataTable = this.core.getSqlManager().getUserDataTable();
      InGameProfileTableV3 inGameProfileTable = this.core.getSqlManager().getInGameProfileTable();
      UUID onlineUUID = onlineProfile.getId();
      int serviceId = serviceConfig.getId();
      String loginName = onlineProfile.getName();

      UUID inGameUUID = userDataTable.getInGameUUID(onlineUUID, serviceId);
      if (inGameUUID == null) {
         // 始终使用登录服务器（正版 / LittleSkin）返回的 UUID，绝不生成离线 UUID。
         inGameUUID = onlineUUID;
         synchronized (LoginValidator.class) {
            while (inGameProfileTable.dataExists(inGameUUID)) {
               LoggerProvider.getLogger().warn(String.format("UUID %s has been used and will take a random value.", inGameUUID));
               inGameUUID = UUID.randomUUID();
            }

            userDataTable.setInGameUUID(onlineUUID, serviceId, inGameUUID);
         }
      }

      if (this.core.getPluginConfig().isAutoNameChange() && onlineNameUpdated) {
         String username = inGameProfileTable.getUsername(inGameUUID);
         if (!ValueUtil.isEmpty(username)) {
            inGameProfileTable.eraseUsername(username);
         }
      }

      boolean exist = inGameProfileTable.dataExists(inGameUUID);
      if (exist) {
         String username = inGameProfileTable.getUsername(inGameUUID);
         if (!ValueUtil.isEmpty(username)) {
            return LoginValidator.Result.ofAllowed(this.inGameProfile(onlineProfile, inGameUUID, username));
         }
      }

      String fixName = serviceConfig.generateName(loginName);
      if (fixName.isEmpty()) {
         fixName = "1";
      }

      String initFixName = fixName;
      if (this.core.getPluginConfig().isNameCorrect()) {
         boolean modified = false;
         UUID ownerUUID;
         while ((ownerUUID = inGameProfileTable.getInGameUUIDIgnoreCase(fixName)) != null && !ownerUUID.equals(inGameUUID)) {
            fixName = this.incrementString(fixName);
            modified = true;
         }

         if (modified) {
            UUID finalInGameUUID = inGameUUID;
            String finalFixName = fixName;
            LoggerProvider.getLogger().warn(String.format("The name %s is occupied, change it to %s.", initFixName, fixName));
            this.core
               .getPlugin()
               .getRunServer()
               .getScheduler()
               .submitAsync(
                  () -> {
                     IPlayer player = this.core.getPlugin().getRunServer().getPlayerManager().getPlayer(finalInGameUUID);
                     if (player != null) {
                        player.sendMessagePL(
                           this.core
                              .getLanguageHandler()
                              .getMessage("name_correct_info", new Pair("old_name", initFixName), new Pair("new_name", finalFixName))
                        );
                     }
                  },
                  2000L
               );
         }
      }

      try {
         if (exist) {
            inGameProfileTable.updateUsername(inGameUUID, fixName);
         } else {
            inGameProfileTable.insertNewData(inGameUUID, fixName);
         }
      } catch (SQLIntegrityConstraintViolationException e) {
         return LoginValidator.Result.ofDisallowed(
            this.core.getLanguageHandler().getMessage("auth_validate_failed_username_repeated", new Pair("name", fixName))
         );
      }

      return LoginValidator.Result.ofAllowed(this.inGameProfile(onlineProfile, inGameUUID, fixName));
   }

   private GameProfile inGameProfile(GameProfile onlineProfile, UUID inGameUUID, String name) {
      GameProfile inGameProfile = onlineProfile.clone();
      inGameProfile.setId(inGameUUID);
      inGameProfile.setName(name);
      return inGameProfile;
   }

   private String incrementString(String source) {
      if (source.isEmpty()) {
         return "1";
      }

      char c = source.charAt(source.length() - 1);
      if (!Character.isDigit(c)) {
         return source + "1";
      }

      int i = Character.getNumericValue(c);
      return i == 9
         ? this.incrementString(source.substring(0, source.length() - 1)) + "0"
         : source.substring(0, source.length() - 1) + (i + 1);
   }

   public static final class Result {
      private final GameProfile inGameProfile;
      private final String disallowMessage;

      private Result(GameProfile inGameProfile, String disallowMessage) {
         this.inGameProfile = inGameProfile;
         this.disallowMessage = disallowMessage;
      }

      public static Result ofAllowed(GameProfile inGameProfile) {
         return new Result(inGameProfile, null);
      }

      public static Result ofDisallowed(String disallowMessage) {
         return new Result(null, disallowMessage);
      }

      public boolean isAllowed() {
         return this.inGameProfile != null;
      }

      @Generated
      public GameProfile getInGameProfile() {
         return this.inGameProfile;
      }

      @Generated
      public String getDisallowMessage() {
         return this.disallowMessage;
      }
   }
}
