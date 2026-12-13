package com.rserene.chosen.server.core.auth;

import lombok.Generated;
import com.rserene.chosen.server.api.internal.auth.AuthResult;
import com.rserene.chosen.server.api.internal.auth.AuthResult.Result;
import com.rserene.chosen.server.api.profile.GameProfile;
import com.rserene.chosen.server.core.configuration.service.BaseServiceConfig;

/** 一次登录鉴权的结论：允许（带游戏内档案）或拒绝（带踢出消息）。 */
public class LoginAuthResult implements AuthResult {
   private final GameProfile response;
   private final GameProfile onlineProfile;
   private final BaseServiceConfig serviceConfig;
   private final String kickMessage;
   private final Result result;

   private LoginAuthResult(GameProfile response, GameProfile onlineProfile, BaseServiceConfig serviceConfig, String kickMessage, Result result) {
      this.response = response;
      this.onlineProfile = onlineProfile;
      this.serviceConfig = serviceConfig;
      this.kickMessage = kickMessage;
      this.result = result;
   }

   public static LoginAuthResult ofAllowed(GameProfile inGameProfile, GameProfile onlineProfile, BaseServiceConfig serviceConfig) {
      return new LoginAuthResult(inGameProfile, onlineProfile, serviceConfig, null, Result.ALLOW);
   }

   public static LoginAuthResult ofDisallowed(String kickMessage) {
      return new LoginAuthResult(null, null, null, kickMessage, Result.DISALLOW);
   }

   public static LoginAuthResult ofError(String kickMessage) {
      return new LoginAuthResult(null, null, null, kickMessage, Result.ERROR);
   }

   @Generated
   public GameProfile getOnlineProfile() {
      return this.onlineProfile;
   }

   @Generated
   public BaseServiceConfig getServiceConfig() {
      return this.serviceConfig;
   }

   @Generated
   @Override
   public GameProfile getResponse() {
      return this.response;
   }

   @Generated
   @Override
   public String getKickMessage() {
      return this.kickMessage;
   }

   @Generated
   @Override
   public Result getResult() {
      return this.result;
   }
}
