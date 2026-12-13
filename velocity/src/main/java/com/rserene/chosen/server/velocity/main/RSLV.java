package com.rserene.chosen.server.velocity.main;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.proxy.VelocityServer;
import java.io.File;
import java.nio.file.Path;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.injector.Injector;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.main.RSLVCoreAPI;
import com.rserene.chosen.server.api.internal.plugin.IPlugin;
import com.rserene.chosen.server.loader.main.PluginLoader;
import com.rserene.chosen.server.velocity.logger.Slf4jLoggerBridge;
import org.slf4j.Logger;

public class RSLV implements IPlugin {
   private static RSLV instance;
   private final Path dataDirectory;
   private final VelocityServer server;
   private final com.rserene.chosen.server.velocity.impl.VelocityServer runServer;
   private final PluginLoader pluginLoader;
   private RSLVCoreAPI RSLVCoreAPI;

   @Inject
   public RSLV(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
      instance = this;
      this.server = (VelocityServer)server;
      this.runServer = new com.rserene.chosen.server.velocity.impl.VelocityServer(this.server);
      this.dataDirectory = dataDirectory;
      LoggerProvider.setLogger(new Slf4jLoggerBridge(logger));
      this.pluginLoader = new PluginLoader(this);

      try {
         this.pluginLoader.load("RSLV-Velocity-Injector.JarFile");
      } catch (Exception e) {
         LoggerProvider.getLogger().error("An exception was encountered while initializing the plugin.", e);
         server.shutdown();
      }
   }

   @Subscribe
   public void onInitialize(ProxyInitializeEvent event) {
      try {
         this.RSLVCoreAPI = this.pluginLoader.getCoreObject();
         this.RSLVCoreAPI.load();
         Injector injector = (Injector)this.pluginLoader
            .findClass("com.rserene.chosen.server.velocity.injector.LoginPacketInjector")
            .getConstructor()
            .newInstance();
         injector.inject(this.RSLVCoreAPI);
      } catch (Throwable e) {
         LoggerProvider.getLogger().error("An exception was encountered while loading the plugin.", e);
         this.server.shutdown();
         return;
      }

      new GlobalListener(this).register();
      new CommandHandler(this).register("RSLV");
   }

   @Subscribe
   public void onDisable(ProxyShutdownEvent event) {
      try {
         // RSLVCore.close() 内部按 “停止调度线程池 -> 等待异步任务 -> 回写配置 -> 释放连接池” 的顺序执行，
         // 必须先于 pluginLoader.close()（那会关闭类加载器并清理临时 jar）。
         if (this.RSLVCoreAPI != null) {
            this.RSLVCoreAPI.close();
         }
      } catch (Throwable e) {
         LoggerProvider.getLogger().error("An exception was encountered while close the plugin", e);
      }

      try {
         this.pluginLoader.close();
      } catch (Throwable e) {
         LoggerProvider.getLogger().error("An exception was encountered while close the plugin loader", e);
      } finally {
         this.RSLVCoreAPI = null;
         this.server.shutdown();
      }
   }

   @Override
   public File getDataFolder() {
      return this.dataDirectory.toFile();
   }

   @Override
   public File getTempFolder() {
      return new File(this.getDataFolder(), "tmp");
   }

   @Override
   public com.rserene.chosen.server.velocity.impl.VelocityServer getRunServer() {
      return this.runServer;
   }

   @Generated
   public static RSLV getInstance() {
      return instance;
   }

   @Generated
   public VelocityServer getServer() {
      return this.server;
   }

   @Generated
   public RSLVCoreAPI getRSLVCoreAPI() {
      return this.RSLVCoreAPI;
   }
}
