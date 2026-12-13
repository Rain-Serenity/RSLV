package com.rserene.chosen.server.core.auth.service;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.profile.GameProfile;
import com.rserene.chosen.server.core.configuration.service.BaseServiceConfig;
import com.rserene.chosen.server.core.configuration.service.yggdrasil.BaseYggdrasilServiceConfig;
import com.rserene.chosen.server.core.main.RSLVCore;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 向正版 / LittleSkin 的会话服务器发起 hasJoined 校验。
 *
 * <p>校验顺序：只有当用户名已经绑定过游戏内档案时，才优先使用该档案关联的服务，
 * 避免同一个玩家在多个服务之间来回串号。
 */
public class YggdrasilService {
   private final RSLVCore core;
   private final Map<Integer, OkHttpClient> clients = new ConcurrentHashMap<>();

   public YggdrasilService(RSLVCore core) {
      this.core = core;
   }

   public YggdrasilResult hasJoined(String username, String serverId, String ip) throws SQLException {
      List<BaseYggdrasilServiceConfig> configs = new ArrayList<>();

      for (BaseServiceConfig config : this.core.getPluginConfig().getServiceIdMap().values()) {
         if (config instanceof BaseYggdrasilServiceConfig yggdrasilConfig) {
            configs.add(yggdrasilConfig);
         }
      }

      if (configs.isEmpty()) {
         return YggdrasilResult.ofNoService();
      }

      boolean serverBreakdown = false;
      for (BaseYggdrasilServiceConfig config : this.order(configs, username)) {
         YggdrasilResult result = this.call(config, username, serverId, ip);
         if (result.isAllowed()) {
            return result;
         }

         if (result.getReason() == YggdrasilResult.Reason.SERVER_BREAKDOWN) {
            serverBreakdown = true;
         }
      }

      return serverBreakdown ? YggdrasilResult.ofServerBreakdown() : YggdrasilResult.ofValidationFailed();
   }

   private List<BaseYggdrasilServiceConfig> order(List<BaseYggdrasilServiceConfig> configs, String username) throws SQLException {
      if (configs.size() == 1) {
         return configs;
      }

      UUID inGameUUID = this.core.getSqlManager().getInGameProfileTable().getInGameUUIDIgnoreCase(username);
      if (inGameUUID == null) {
         return configs;
      }

      List<BaseYggdrasilServiceConfig> ordered = new ArrayList<>();
      for (Integer serviceId : this.core.getSqlManager().getUserDataTable().getOnlineServiceIds(inGameUUID)) {
         configs.stream().filter(c -> c.getId() == serviceId).findFirst().ifPresent(ordered::add);
      }

      for (BaseYggdrasilServiceConfig config : configs) {
         if (!ordered.contains(config)) {
            ordered.add(config);
         }
      }

      return ordered;
   }

   private YggdrasilResult call(BaseYggdrasilServiceConfig config, String username, String serverId, String ip) {
      Request request = new Request.Builder()
         .get()
         .url(config.generateAuthURL(username, serverId, ip))
         .header("User-Agent", this.core.getHttpRequestHeaderUserAgent())
         .build();

      try (Response response = this.client(config.getTimeout()).newCall(request).execute()) {
         if (!response.isSuccessful() || response.body() == null) {
            return YggdrasilResult.ofValidationFailed();
         }

         GameProfile profile = this.core.getGson().fromJson(response.body().string(), GameProfile.class);
         if (profile == null || profile.getId() == null) {
            return YggdrasilResult.ofValidationFailed();
         }

         return YggdrasilResult.ofAllowed(profile, config);
      } catch (IOException e) {
         LoggerProvider.getLogger().debug("The yggdrasil service whose id is " + config.getId() + " is unavailable.", e);
         return YggdrasilResult.ofServerBreakdown();
      }
   }

   private OkHttpClient client(int timeout) {
      return this.clients.computeIfAbsent(timeout, t -> new OkHttpClient.Builder()
         .connectTimeout(Duration.ofMillis(t))
         .readTimeout(Duration.ofMillis(t))
         .writeTimeout(Duration.ofMillis(t))
         .build());
   }
}
