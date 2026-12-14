package com.rserene.chosen.server.velocity.main;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.proxy.VelocityServer;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.injector.Injector;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.main.RSLVCoreAPI;
import com.rserene.chosen.server.api.internal.plugin.IPlugin;
import com.rserene.chosen.server.loader.main.PluginLoader;
import com.rserene.chosen.server.velocity.logger.Slf4jLoggerBridge;
import org.slf4j.LoggerFactory;

public class RSLV implements IPlugin {
   private static RSLV instance;
   private final Path dataDirectory;
   private final VelocityServer server;
   private final com.rserene.chosen.server.velocity.impl.VelocityServer runServer;
   private final PluginLoader pluginLoader;
   private RSLVCoreAPI RSLVCoreAPI;

   @Inject
   public RSLV(ProxyServer server, @DataDirectory Path dataDirectory) {
      instance = this;
      this.server = (VelocityServer)server;
      this.runServer = new com.rserene.chosen.server.velocity.impl.VelocityServer(this.server);
      // 日志前缀使用 RSLV，而不是 Velocity 按插件 id（rslv）生成的 logger 名。
      LoggerProvider.setLogger(new Slf4jLoggerBridge(LoggerFactory.getLogger("RSLV")));
      this.dataDirectory = RSLV.resolveDataDirectory(dataDirectory);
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
      new CommandHandler(this).register("rslv");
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

   /**
    * 数据目录统一为 {@code plugins/RSLV}，并从旧版本的 {@code plugins/rslv} 自动迁移。
    *
    * <p>Velocity 的插件 id 只允许小写（{@code [a-z][a-z0-9-_]{0,63}}），
    * 所以注入的目录名固定是 rslv，这里在构造阶段把它改名成 RSLV。
    */
   private static Path resolveDataDirectory(Path injected) {
      Path parent = injected.getParent();
      if (parent == null) {
         return injected;
      }

      Path target = parent.resolve("RSLV");

      // 注意：Windows 上 Path.equals 大小写不敏感，plugins/rslv 与 plugins/RSLV 会判等，
      // 因此这里按文件名精确比较，避免误判为“已经是 RSLV”而跳过改名。
      if (injected.getFileName() != null && "RSLV".equals(injected.getFileName().toString())) {
         return injected;
      }

      boolean injectedExists = Files.exists(injected);
      boolean targetExists = Files.exists(target);

      if (injectedExists && targetExists) {
         try {
            if (Files.isSameFile(injected, target)) {
               // 大小写不敏感的文件系统（Windows）：目录已存在，只是名字大小写不对，做一次原地改名。
               Path temporary = parent.resolve(".RSLV-rename");
               Files.move(injected, temporary);
               Files.move(temporary, target);
               LoggerProvider.getLogger().info("Renamed the data folder " + injected + " to " + target + ".");
               return target;
            }
         } catch (Exception e) {
            LoggerProvider.getLogger().debug("Unable to normalize the data folder name.", e);
         }

         LoggerProvider.getLogger()
            .warn("Both " + injected + " and " + target + " exist, RSLV will use " + target + ", the old folder is ignored.");
         return target;
      }

      if (!injectedExists) {
         return target;
      }

      try {
         Files.move(injected, target, StandardCopyOption.ATOMIC_MOVE);
      } catch (Exception e) {
         try {
            Files.move(injected, target);
         } catch (Exception failure) {
            LoggerProvider.getLogger()
               .warn("Unable to migrate the data folder to " + target + ", RSLV keeps using " + injected + ".", failure);
            return injected;
         }
      }

      LoggerProvider.getLogger().info("Migrated the data folder from " + injected + " to " + target + ".");
      return target;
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
