package com.rserene.chosen.server.core.auth.service;

import lombok.Generated;
import com.rserene.chosen.server.api.profile.GameProfile;
import com.rserene.chosen.server.core.configuration.service.yggdrasil.BaseYggdrasilServiceConfig;

/** 单个 Yggdrasil 服务的 hasJoined 结果。 */
public class YggdrasilResult {
   private final YggdrasilResult.Reason reason;
   private final GameProfile profile;
   private final BaseYggdrasilServiceConfig serviceConfig;

   private YggdrasilResult(YggdrasilResult.Reason reason, GameProfile profile, BaseYggdrasilServiceConfig serviceConfig) {
      this.reason = reason;
      this.profile = profile;
      this.serviceConfig = serviceConfig;
   }

   public static YggdrasilResult ofAllowed(GameProfile profile, BaseYggdrasilServiceConfig serviceConfig) {
      return new YggdrasilResult(Reason.ALLOWED, profile, serviceConfig);
   }

   public static YggdrasilResult ofNoService() {
      return new YggdrasilResult(Reason.NO_SERVICE, null, null);
   }

   public static YggdrasilResult ofValidationFailed() {
      return new YggdrasilResult(Reason.VALIDATION_FAILED, null, null);
   }

   public static YggdrasilResult ofServerBreakdown() {
      return new YggdrasilResult(Reason.SERVER_BREAKDOWN, null, null);
   }

   public boolean isAllowed() {
      return this.reason == Reason.ALLOWED;
   }

   @Generated
   public Reason getReason() {
      return this.reason;
   }

   @Generated
   public GameProfile getProfile() {
      return this.profile;
   }

   @Generated
   public BaseYggdrasilServiceConfig getServiceConfig() {
      return this.serviceConfig;
   }

   public enum Reason {
      ALLOWED,
      SERVER_BREAKDOWN,
      VALIDATION_FAILED,
      NO_SERVICE;
   }
}
