package com.rserene.chosen.server.core.configuration;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.logger.bridges.DebugLoggerBridge;
import com.rserene.chosen.server.api.internal.util.IOUtil;
import com.rserene.chosen.server.api.service.ServiceType;
import com.rserene.chosen.server.core.configuration.service.BaseServiceConfig;
import com.rserene.chosen.server.core.configuration.service.yggdrasil.LittleSkinYggdrasilServiceConfig;
import com.rserene.chosen.server.core.configuration.service.yggdrasil.OfficialYggdrasilServiceConfig;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

/**
 * 插件配置。
 *
 * <p>加载规则：默认文件只在缺失时从 jar 中释放，<b>绝不覆盖</b>用户已存在的文件
 * （旧实现用 cover=true 覆盖 services/*.yml，导致每次重启都被默认值冲掉）。
 * 保存规则：只在内存值与磁盘值确实不同时才写回，且写回方式是"先写临时文件再原子替换"。
 */
public class PluginConfig {
   private final File dataFolder;
   private static final Map<ServiceType, String> onlyOneServiceInfoMap = Map.of(ServiceType.OFFICIAL, "official");
   private boolean debug;
   private boolean forceUseLogin;
   private boolean nameCorrect;
   private boolean autoNameChange;
   private SqlConfig sqlConfig;
   private String nameAllowedRegular;
   private boolean welcomeMsg;
   private boolean stripThirdPartyProfileKey;
   /** 配置是否已成功加载；未加载完成时不允许回写，避免把默认值写到用户文件上。 */
   private boolean loaded;
   /** 每个认证服务配置对应的磁盘文件，保存时按原文件写回。 */
   private final Map<Integer, File> serviceFileMap = new LinkedHashMap<>();
   private Map<Integer, BaseServiceConfig> serviceIdMap = new HashMap<>();

   public PluginConfig(File dataFolder) {
      this.dataFolder = dataFolder;
   }

   public void reload() throws IOException, URISyntaxException {
      this.loaded = false;
      this.serviceFileMap.clear();
      File servicesFolder = new File(this.dataFolder, "services");
      if (!this.dataFolder.exists()) {
         Files.createDirectory(this.dataFolder.toPath());
      }

      if (!servicesFolder.exists()) {
         Files.createDirectory(servicesFolder.toPath());
      }

      // 只在文件缺失时释放默认配置，绝不覆盖用户改过的文件。
      this.saveResource("config.yml");
      this.saveResource("services/official.yml");
      this.saveResource("services/littleskin.yml");

      CommentedConfigurationNode root = ConfigIO.load(new File(this.dataFolder, "config.yml"));
      this.debug = root.node("debug").getBoolean(false);
      if (this.debug) {
         DebugLoggerBridge.startDebugMode();
      } else {
         DebugLoggerBridge.cancelDebugMode();
      }

      this.welcomeMsg = root.node("welcomeMsg").getBoolean(true);
      this.forceUseLogin = root.node("forceUseLogin").getBoolean(true);
      this.nameAllowedRegular = root.node("nameAllowedRegular").getString("^[0-9a-zA-Z_]{3,16}$");
      this.nameCorrect = root.node("nameCorrect").getBoolean(true);
      this.autoNameChange = root.node("autoNameChange").getBoolean(true);
      this.stripThirdPartyProfileKey = root.node("stripThirdPartyProfileKey").getBoolean(true);
      this.sqlConfig = SqlConfig.read(root.node("sql"));

      Map<Integer, BaseServiceConfig> idMap = new HashMap<>();
      List<BaseServiceConfig> read = new ArrayList<>();

      try (Stream<Path> list = Files.list(servicesFolder.toPath())) {
         list.forEach(path -> {
            File file = path.toFile();
            if (!file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".yml")) {
               return;
            }

            try {
               BaseServiceConfig serviceConfig = this.readServiceConfig(ConfigIO.load(file));
               read.add(serviceConfig);
               this.serviceFileMap.put(serviceConfig.getId(), file);
            } catch (Exception e) {
               LoggerProvider.getLogger().error(new ConfException("Unable to read authentication service config under file " + path, e));
            }
         });
      }

      Set<ServiceType> notRepeat = new HashSet<>();
      for (BaseServiceConfig config : read) {
         if (onlyOneServiceInfoMap.containsKey(config.getServiceType()) && !notRepeat.add(config.getServiceType())) {
            throw new ConfException(
               String.format(
                  "Duplicates are not allowed for authentication services of type %s, but more than one was found.",
                  onlyOneServiceInfoMap.get(config.getServiceType())
               )
            );
         }
      }

      for (BaseServiceConfig config : read) {
         if (idMap.containsKey(config.getId())) {
            throw new ConfException(String.format("The same authentication service id value %d exists.", config.getId()));
         }

         idMap.put(config.getId(), config);
      }

      idMap.forEach((id, config) -> {
         if (config.getName().equalsIgnoreCase("unnamed")) {
            LoggerProvider.getLogger().warn(String.format("The name of authentication service whose id is %d has not been set.", id));
         }

         LoggerProvider.getLogger().info(String.format("Add a authentication service with id %d and name %s.", id, config.getName()));
      });

      if (idMap.isEmpty()) {
         LoggerProvider.getLogger().warn("The server has not added any authentication service, which will prevent all players from logging in.");
      } else {
         LoggerProvider.getLogger().info(String.format("Added %d authentication services.", idMap.size()));
      }

      this.serviceIdMap = Collections.unmodifiableMap(idMap);
      this.loaded = true;
   }

   private BaseServiceConfig readServiceConfig(CommentedConfigurationNode node) throws SerializationException, ConfException {
      CommentedConfigurationNode nodeId = node.node("id");
      if (nodeId.empty()) {
         throw new ConfException("service id is null.");
      }

      int id = nodeId.getInt();
      String name = node.node("name").getString("Unnamed");
      ServiceType serviceType = node.node("serviceType").get(ServiceType.class);
      if (serviceType == null) {
         throw new ConfException("service type is null.");
      }

      if (!node.node("initUUID").virtual()) {
         LoggerProvider.getLogger()
            .warn("The initUUID option of authentication service " + id + " is no longer supported, the UUID returned by the login server is always used.");
      }

      String initNameFormat = node.node("initNameFormat").getString("{name}");
      CommentedConfigurationNode yggdrasilAuthNode = node.node("yggdrasilAuth");
      boolean trackIp = yggdrasilAuthNode.node("trackIp").getBoolean(false);
      int timeout = yggdrasilAuthNode.node("timeout").getInt(10000);

      if (serviceType == ServiceType.OFFICIAL) {
         return new OfficialYggdrasilServiceConfig(
            id,
            name,
            initNameFormat,
            trackIp,
            timeout,
            yggdrasilAuthNode.node("official").node("sessionServer").getString("https://sessionserver.mojang.com")
         );
      }

      if (serviceType == ServiceType.LITTLESKIN) {
         return new LittleSkinYggdrasilServiceConfig(
            id,
            name,
            initNameFormat,
            trackIp,
            timeout,
            yggdrasilAuthNode.node("littleSkin").node("apiRoot").getString("https://littleskin.cn/api/yggdrasil")
         );
      }

      throw new ConfException("Unknown service type " + serviceType.name());
   }

   /** 把当前内存中的配置回写到磁盘（关闭插件、配置变更时调用）。 */
   public void save() throws IOException {
      if (!this.loaded) {
         LoggerProvider.getLogger().debug("The configuration has not been loaded, skip saving it back to disk.");
         return;
      }

      this.saveMainConfig();
      this.saveServiceConfigs();
   }

   private void saveMainConfig() {
      File configFile = new File(this.dataFolder, "config.yml");

      try {
         CommentedConfigurationNode node = ConfigIO.load(configFile);
         boolean changed = ConfigIO.setValue(node.node("debug"), this.debug);
         changed |= ConfigIO.setValue(node.node("welcomeMsg"), this.welcomeMsg);
         changed |= ConfigIO.setValue(node.node("forceUseLogin"), this.forceUseLogin);
         changed |= ConfigIO.setValue(node.node("nameAllowedRegular"), this.nameAllowedRegular);
         changed |= ConfigIO.setValue(node.node("nameCorrect"), this.nameCorrect);
         changed |= ConfigIO.setValue(node.node("autoNameChange"), this.autoNameChange);
         changed |= ConfigIO.setValue(node.node("stripThirdPartyProfileKey"), this.stripThirdPartyProfileKey);
         changed |= SqlConfig.write(node.node("sql"), this.sqlConfig);
         if (changed && ConfigIO.saveIfChanged(configFile, node)) {
            LoggerProvider.getLogger().info("The configuration file config.yml has been saved.");
         }
      } catch (Exception e) {
         LoggerProvider.getLogger().error(new ConfException("Unable to save the configuration file " + configFile, e));
      }
   }

   private void saveServiceConfigs() {
      for (Map.Entry<Integer, File> entry : this.serviceFileMap.entrySet()) {
         BaseServiceConfig config = this.serviceIdMap.get(entry.getKey());
         File file = entry.getValue();
         if (config == null || !file.exists()) {
            continue;
         }

         try {
            CommentedConfigurationNode node = ConfigIO.load(file);
            if (config.write(node) && ConfigIO.saveIfChanged(file, node)) {
               LoggerProvider.getLogger().info("The authentication service config file " + file.getName() + " has been saved.");
            }
         } catch (Exception e) {
            LoggerProvider.getLogger().error(new ConfException("Unable to save the authentication service config file " + file, e));
         }
      }
   }

   /** 释放 jar 内的默认配置文件；文件已存在时不做任何事。 */
   private void saveResource(String path) throws IOException {
      File file = new File(this.dataFolder, path);
      if (file.exists()) {
         return;
      }

      File parent = file.getParentFile();
      if (parent != null && !parent.exists()) {
         Files.createDirectories(parent.toPath());
      }

      try (
         InputStream is = Objects.requireNonNull(this.getClass().getResourceAsStream("/" + path));
         FileOutputStream fs = new FileOutputStream(file)
      ) {
         IOUtil.copy(is, fs);
      }

      LoggerProvider.getLogger().info("Extract: " + path);
   }

   @Generated
   public boolean isDebug() {
      return this.debug;
   }

   @Generated
   public boolean isForceUseLogin() {
      return this.forceUseLogin;
   }

   @Generated
   public boolean isNameCorrect() {
      return this.nameCorrect;
   }

   @Generated
   public boolean isAutoNameChange() {
      return this.autoNameChange;
   }

   @Generated
   public SqlConfig getSqlConfig() {
      return this.sqlConfig;
   }

   @Generated
   public String getNameAllowedRegular() {
      return this.nameAllowedRegular;
   }

   @Generated
   public boolean isStripThirdPartyProfileKey() {
      return this.stripThirdPartyProfileKey;
   }

   @Generated
   public boolean isWelcomeMsg() {
      return this.welcomeMsg;
   }

   @Generated
   public Map<Integer, BaseServiceConfig> getServiceIdMap() {
      return this.serviceIdMap;
   }

}
