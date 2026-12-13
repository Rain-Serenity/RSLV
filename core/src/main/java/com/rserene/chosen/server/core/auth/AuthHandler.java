package com.rserene.chosen.server.core.auth;

import com.rserene.chosen.server.api.internal.auth.AuthAPI;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.core.auth.service.YggdrasilResult;
import com.rserene.chosen.server.core.auth.service.YggdrasilService;
import com.rserene.chosen.server.core.main.RSLVCore;

/**
 * 登录鉴权入口：先向 Yggdrasil 服务确认会话，再做本地校验与游戏内档案分配。
 */
public class AuthHandler implements AuthAPI {
   private final RSLVCore core;
   private final YggdrasilService yggdrasilService;
   private final LoginValidator loginValidator;

   public AuthHandler(RSLVCore core) {
      this.core = core;
      this.yggdrasilService = new YggdrasilService(core);
      this.loginValidator = new LoginValidator(core);
   }

   @Override
   public LoginAuthResult auth(String username, String serverId, String ip) {
      YggdrasilResult yggdrasil;
      try {
         yggdrasil = this.yggdrasilService.hasJoined(username, serverId, ip);
      } catch (Exception e) {
         LoggerProvider.getLogger().error("An exception occurred while processing the hasJoined request.", e);
         return LoginAuthResult.ofError(this.core.getLanguageHandler().getMessage("auth_yggdrasil_error"));
      }

      if (!yggdrasil.isAllowed()) {
         return LoginAuthResult.ofDisallowed(this.messageOf(yggdrasil.getReason()));
      }

      try {
         LoginValidator.Result result = this.loginValidator.validate(yggdrasil.getProfile(), yggdrasil.getServiceConfig());
         if (!result.isAllowed()) {
            return LoginAuthResult.ofDisallowed(result.getDisallowMessage());
         }

         LoggerProvider.getLogger()
            .info(
               String.format(
                  "%s(uuid: %s) from authentication service %s(sid: %d) has been authenticated, profile redirected to %s(uuid: %s).",
                  yggdrasil.getProfile().getName(),
                  yggdrasil.getProfile().getId(),
                  yggdrasil.getServiceConfig().getName(),
                  yggdrasil.getServiceConfig().getId(),
                  result.getInGameProfile().getName(),
                  result.getInGameProfile().getId()
               )
            );
         this.core.getPlayerHandler().recordLogin(result.getInGameProfile().getId(), yggdrasil.getProfile(), yggdrasil.getServiceConfig());
         return LoginAuthResult.ofAllowed(result.getInGameProfile(), yggdrasil.getProfile(), yggdrasil.getServiceConfig());
      } catch (Exception e) {
         LoggerProvider.getLogger().error("An exception occurred while processing the validation request.", e);
         return LoginAuthResult.ofError(this.core.getLanguageHandler().getMessage("auth_validate_error"));
      }
   }

   private String messageOf(YggdrasilResult.Reason reason) {
      return switch (reason) {
         case NO_SERVICE -> this.core.getLanguageHandler().getMessage("auth_failed_no_yggdrasil_service");
         case SERVER_BREAKDOWN -> this.core.getLanguageHandler().getMessage("auth_yggdrasil_failed_server_down");
         case VALIDATION_FAILED -> this.core.getLanguageHandler().getMessage("auth_yggdrasil_failed_validation_failed");
         default -> this.core.getLanguageHandler().getMessage("auth_yggdrasil_failed_unknown");
      };
   }
}
