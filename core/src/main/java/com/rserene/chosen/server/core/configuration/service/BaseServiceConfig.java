package com.rserene.chosen.server.core.configuration.service;

import lombok.Generated;
import com.rserene.chosen.server.api.service.IService;
import com.rserene.chosen.server.api.service.ServiceType;
import com.rserene.chosen.server.core.configuration.ConfException;
import com.rserene.chosen.server.core.configuration.ConfigIO;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public abstract class BaseServiceConfig implements IService {
   private final int id;
   private final String name;
   private final String initNameFormat;

   protected BaseServiceConfig(int id, String name, String initNameFormat) throws ConfException {
      this.id = id;
      this.name = name;
      this.initNameFormat = initNameFormat;
      if (id > 127 || id < 0) {
         throw new ConfException(String.format("Yggdrasil id %d is out of bounds, The value can only be between 0 and 127.", id));
      }
   }

   public String generateName(String loginName) {
      return this.initNameFormat.replace("{name}", loginName).replace(" ", "_");
   }

   /**
    * 把当前值写回配置节点；只在文件中已存在该键且值确实不同时才写入，避免覆盖用户文件。
    *
    * @return true 表示有值发生了变化，需要写回磁盘。
    */
   public boolean write(CommentedConfigurationNode node) throws SerializationException {
      boolean changed = ConfigIO.setValue((CommentedConfigurationNode)node.node(new Object[]{"id"}), this.id);
      changed |= ConfigIO.setValue((CommentedConfigurationNode)node.node(new Object[]{"name"}), this.name);
      changed |= ConfigIO.setValue((CommentedConfigurationNode)node.node(new Object[]{"serviceType"}), this.getServiceType());
      changed |= ConfigIO.setValue((CommentedConfigurationNode)node.node(new Object[]{"initNameFormat"}), this.initNameFormat);
      return changed;
   }

   @Override
   public int getServiceId() {
      return this.id;
   }

   @NotNull
   @Override
   public String getServiceName() {
      return this.name;
   }

   @NotNull
   @Override
   public abstract ServiceType getServiceType();

   @Generated
   public int getId() {
      return this.id;
   }

   @Generated
   public String getName() {
      return this.name;
   }

   @Generated
   public String getInitNameFormat() {
      return this.initNameFormat;
   }
}
