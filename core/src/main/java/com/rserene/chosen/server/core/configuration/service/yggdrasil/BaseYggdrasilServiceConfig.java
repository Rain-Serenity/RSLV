package com.rserene.chosen.server.core.configuration.service.yggdrasil;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.util.Pair;
import com.rserene.chosen.server.api.internal.util.ValueUtil;
import com.rserene.chosen.server.core.configuration.ConfigIO;
import com.rserene.chosen.server.core.configuration.service.BaseServiceConfig;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

public abstract class BaseYggdrasilServiceConfig extends BaseServiceConfig {
   private final boolean trackIp;
   private final int timeout;

   protected BaseYggdrasilServiceConfig(
      int id, String name, String initNameFormat, boolean trackIp, int timeout
   ) throws com.rserene.chosen.server.core.configuration.ConfException {
      super(id, name, initNameFormat);
      this.trackIp = trackIp;
      this.timeout = timeout;
   }

   public String generateAuthURL(String username, String serverId, String ip) {
      return ValueUtil.transPapi(
         this.getAuthURL(),
         new Pair("username", URLEncoder.encode(username, StandardCharsets.UTF_8)),
         new Pair("serverId", URLEncoder.encode(serverId, StandardCharsets.UTF_8)),
         new Pair("ip", this.generateTraceIpContent(ip))
      );
   }

   private String generateTraceIpContent(String ip) {
      if (!this.trackIp || ValueUtil.isEmpty(ip)) {
         return "";
      }

      return ValueUtil.transPapi(this.getAuthTrackIpContent(), new Pair("ip", ip));
   }

   @Override
   public boolean write(CommentedConfigurationNode node) throws SerializationException {
      boolean changed = super.write(node);
      CommentedConfigurationNode yggdrasilAuthNode = (CommentedConfigurationNode)node.node(new Object[]{"yggdrasilAuth"});
      changed |= ConfigIO.setValue((CommentedConfigurationNode)yggdrasilAuthNode.node(new Object[]{"trackIp"}), this.trackIp);
      changed |= ConfigIO.setValue((CommentedConfigurationNode)yggdrasilAuthNode.node(new Object[]{"timeout"}), this.timeout);
      return changed;
   }

   protected abstract String getAuthURL();

   protected abstract String getAuthTrackIpContent();

   @Generated
   public boolean isTrackIp() {
      return this.trackIp;
   }

   @Generated
   public int getTimeout() {
      return this.timeout;
   }
}
