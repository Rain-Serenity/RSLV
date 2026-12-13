package com.rserene.chosen.server.core.configuration.service.yggdrasil;

import lombok.Generated;
import com.rserene.chosen.server.api.service.ServiceType;
import com.rserene.chosen.server.core.configuration.ConfException;
import com.rserene.chosen.server.core.configuration.ConfigIO;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public class LittleSkinYggdrasilServiceConfig extends BaseYggdrasilServiceConfig {
   /** 配置文件中的原始值，写回磁盘时原样使用。 */
   private final String apiRoot;
   /** 归一化后的地址（以 / 结尾），拼接 URL 时使用。 */
   private final String apiRootBase;

   public LittleSkinYggdrasilServiceConfig(
      int id, String name, String initNameFormat, boolean trackIp, int timeout, String apiRoot
   ) throws ConfException {
      super(id, name, initNameFormat, trackIp, timeout);
      this.apiRoot = apiRoot;
      this.apiRootBase = apiRoot.endsWith("/") ? apiRoot : apiRoot.concat("/");
   }

   @Override
   public boolean write(CommentedConfigurationNode node) throws SerializationException {
      boolean changed = super.write(node);
      changed |= ConfigIO.setValue(
         ((CommentedConfigurationNode)((CommentedConfigurationNode)node.node(new Object[]{"yggdrasilAuth"})).node(new Object[]{"littleSkin"}))
            .node(new Object[]{"apiRoot"}),
         this.apiRoot
      );
      return changed;
   }

   @Override
   protected String getAuthURL() {
      return this.apiRootBase.concat("sessionserver/session/minecraft/hasJoined?username={0}&serverId={1}{2}");
   }

   @Override
   protected String getAuthTrackIpContent() {
      return "&ip={0}";
   }

   @NotNull
   @Override
   public ServiceType getServiceType() {
      return ServiceType.LITTLESKIN;
   }

   @Generated
   public String getApiRoot() {
      return this.apiRoot;
   }
}
