package com.rserene.chosen.server.core.main;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.net.URISyntaxException;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.main.RSLVCoreAPI;
import com.rserene.chosen.server.api.internal.plugin.BaseScheduler;
import com.rserene.chosen.server.api.internal.plugin.IPlugin;
import com.rserene.chosen.server.api.profile.GameProfile;
import com.rserene.chosen.server.api.profile.Property;
import com.rserene.chosen.server.core.auth.AuthHandler;
import com.rserene.chosen.server.core.auth.serialize.GameProfileSerializer;
import com.rserene.chosen.server.core.auth.serialize.PropertySerializer;
import com.rserene.chosen.server.core.command.CommandHandler;
import com.rserene.chosen.server.core.configuration.PluginConfig;
import com.rserene.chosen.server.core.database.SQLManager;
import com.rserene.chosen.server.core.handle.PlayerHandler;
import com.rserene.chosen.server.core.language.LanguageHandler;

public class RSLVCore implements RSLVCoreAPI {
   /** 关闭时等待异步任务结束的最长时间（毫秒）。 */
   public static final long SHUTDOWN_TIMEOUT_MILLIS = 5000L;
   private final IPlugin plugin;
   private final AtomicBoolean closed = new AtomicBoolean(false);
   private final BuildManifest buildManifest;
   private final SQLManager sqlManager;
   private final PluginConfig pluginConfig;
   private final AuthHandler authHandler;
   private final CommandHandler commandHandler;
   private final LanguageHandler languageHandler;
   private final PlayerHandler playerHandler;
   private final Gson gson;
   private final String httpRequestHeaderUserAgent = "RSLV/1.1.1";

   public RSLVCore(IPlugin plugin) {
      this.plugin = plugin;
      this.buildManifest = new BuildManifest();
      this.languageHandler = new LanguageHandler(this);
      this.pluginConfig = new PluginConfig(plugin.getDataFolder());
      this.sqlManager = new SQLManager(this);
      this.authHandler = new AuthHandler(this);
      this.commandHandler = new CommandHandler(this);
      this.playerHandler = new PlayerHandler(this);
      this.gson = new GsonBuilder()
         .setPrettyPrinting()
         .registerTypeAdapter(GameProfile.class, new GameProfileSerializer())
         .registerTypeAdapter(Property.class, new PropertySerializer())
         .create();
   }

   public void load() throws IOException, SQLException, ClassNotFoundException, URISyntaxException {
      this.plugin.getRunServer().getConsoleSender().sendMessagePL("\u001b[40;36mRSLV - 正版与 LittleSkin 登录\u001b[0m");
      this.buildManifest.read();
      this.languageHandler.init();
      this.pluginConfig.reload();
      this.sqlManager.init();
      this.commandHandler.init();
      LoggerProvider.getLogger()
         .info(
            String.format(
               "Loaded, using RSLV v%s on %s - %s",
               this.buildManifest.getVersion(),
               this.plugin.getRunServer().getName(),
               this.plugin.getRunServer().getVersion()
            )
         );
      this.checkEnvironment();
   }

   private void checkEnvironment() {
      if (!this.plugin.getRunServer().isOnlineMode()) {
         LoggerProvider.getLogger().error("Please enable online mode, otherwise the plugin will not work!!!");
         LoggerProvider.getLogger().error("Server is closing!!!");
         throw new EnvironmentException("offline mode.");
      }

      if (!this.plugin.getRunServer().isForwarded()) {
         LoggerProvider.getLogger().error("Please enable forwarding, otherwise the plugin will not work!!!");
         LoggerProvider.getLogger().error("Server is closing!!!");
         throw new EnvironmentException("do not forward.");
      }
   }

   public void reload() throws IOException, URISyntaxException {
      this.pluginConfig.reload();
      this.languageHandler.reload();
   }

   /**
    * 关闭插件核心。顺序：置关闭标记 -> 停止调度线程池并等待异步任务 -> 回写配置 -> 释放连接池。
    * 任意一步失败都继续后面的步骤，避免资源泄漏。
    */
   public void close() {
      if (!this.closed.compareAndSet(false, true)) {
         return;
      }

      LoggerProvider.getLogger().info("Closing RSLV...");

      try {
         BaseScheduler scheduler = this.plugin.getRunServer().getScheduler();
         scheduler.shutdown(RSLVCore.SHUTDOWN_TIMEOUT_MILLIS);
      } catch (Exception e) {
         LoggerProvider.getLogger().error("An exception occurred while stopping the async scheduler.", e);
      }

      try {
         this.pluginConfig.save();
      } catch (Exception e) {
         LoggerProvider.getLogger().error("An exception occurred while saving the configuration.", e);
      }

      try {
         this.sqlManager.close();
      } catch (Exception e) {
         LoggerProvider.getLogger().error("An exception occurred while closing the database.", e);
      }

      LoggerProvider.getLogger().info("RSLV has been closed.");
   }

   @Override
   public boolean isClosed() {
      return this.closed.get();
   }

   @Override
   public boolean isStripThirdPartyProfileKey() {
      return this.pluginConfig.isStripThirdPartyProfileKey();
   }

   @Override
   public boolean isOfficialService(int serviceId) {
      com.rserene.chosen.server.core.configuration.service.BaseServiceConfig serviceConfig = this.pluginConfig.getServiceIdMap().get(serviceId);
      return serviceConfig != null && serviceConfig.getServiceType() == com.rserene.chosen.server.api.service.ServiceType.OFFICIAL;
   }

   @Generated
   @Override
   public IPlugin getPlugin() {
      return this.plugin;
   }

   @Generated
   public BuildManifest getBuildManifest() {
      return this.buildManifest;
   }

   @Generated
   public SQLManager getSqlManager() {
      return this.sqlManager;
   }

   @Generated
   public PluginConfig getPluginConfig() {
      return this.pluginConfig;
   }

   @Generated
   @Override
   public AuthHandler getAuthHandler() {
      return this.authHandler;
   }

   @Generated
   @Override
   public CommandHandler getCommandHandler() {
      return this.commandHandler;
   }

   @Generated
   @Override
   public LanguageHandler getLanguageHandler() {
      return this.languageHandler;
   }

   @Generated
   @Override
   public PlayerHandler getPlayerHandler() {
      return this.playerHandler;
   }

   @Generated
   public Gson getGson() {
      return this.gson;
   }

   @Generated
   public String getHttpRequestHeaderUserAgent() {
      return this.httpRequestHeaderUserAgent;
   }
}
