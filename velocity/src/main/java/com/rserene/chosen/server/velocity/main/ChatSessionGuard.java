package com.rserene.chosen.server.velocity.main;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.proxy.connection.client.ConnectedPlayer;
import com.velocitypowered.proxy.protocol.ProtocolUtils;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.util.ReferenceCountUtil;
import java.util.concurrent.atomic.AtomicInteger;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;

/**
 * 丢弃外置登录（LittleSkin 等）玩家发往后端的“聊天会话公钥”包。
 *
 * <p>Paper 26.x 会用 Mojang 公钥集校验 {@code ServerboundChatSessionUpdate} 里的 profile public key。
 * LittleSkin 没有 {@code /publickeys} 端点，客户端带来的是启动器账号的 key，与 LittleSkin 档案不匹配，
 * 后端会直接以 <em>Invalid signature for profile public key</em> 踢人；而 {@code enforce-secure-profile}
 * 在 26.x 只控制未签名命令，不再跳过验签。所以只能在代理侧把这个包拦掉。
 *
 * <p>和 LiLogin 的做法一致：Velocity 并没有建模这个包，PLAY 阶段的未知包会以<b>原始 ByteBuf</b>
 * （含 varint 包 ID）继续沿管道传递，因此这里直接解析“包 ID + UUID + PlayerKey 且刚好读完”的报文。
 * 守卫常驻，以覆盖 26.x 的公钥轮换（客户端会周期性重发）。
 */
public final class ChatSessionGuard extends ChannelDuplexHandler {
   private static final String HANDLER_NAME = "rslv-chat-session-guard";
   private static final int MIN_PROTOCOL = 761;
   private final String username;
   private final AtomicInteger dropped = new AtomicInteger();

   private ChatSessionGuard(String username) {
      this.username = username;
   }

   public static void install(Player player) {
      int protocol = player.getProtocolVersion().getProtocol();
      if (protocol < MIN_PROTOCOL) {
         return;
      }

      try {
         ChannelPipeline pipeline = ((ConnectedPlayer)player).getConnection().getChannel().pipeline();
         if (pipeline.get(HANDLER_NAME) != null) {
            return;
         }

         ChatSessionGuard guard = new ChatSessionGuard(player.getUsername());
         if (pipeline.get("handler") != null) {
            pipeline.addBefore("handler", HANDLER_NAME, guard);
         } else if (pipeline.get("minecraft-decoder") != null) {
            pipeline.addAfter("minecraft-decoder", HANDLER_NAME, guard);
         } else {
            LoggerProvider.getLogger().warn("Unable to install the chat session guard for " + player.getUsername() + ", the pipeline layout is unknown.");
         }
      } catch (Throwable e) {
         LoggerProvider.getLogger().debug("Unable to install the chat session guard for " + player.getUsername(), e);
      }
   }

   @Override
   public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
      if (msg instanceof ByteBuf buffer && this.isChatSessionUpdate(buffer)) {
         // 只丢弃，不放行给后端。
         ReferenceCountUtil.release(msg);
         if (this.dropped.incrementAndGet() == 1) {
            LoggerProvider.getLogger().debug("Dropped the chat session public key packet of " + this.username + ".");
         }

         return;
      }

      super.channelRead(ctx, msg);
   }

   /**
    * 判断这个未知包是否为“聊天会话公钥更新”。
    *
    * <p>报文结构：varint 包 ID + 会话 UUID + PlayerKey（过期时间、公钥、签名），且读完后不剩任何字节。
    * 其它未知包要么解析失败，要么还有剩余字段，因此不会被误伤。
    */
   private boolean isChatSessionUpdate(ByteBuf buffer) {
      ByteBuf view = buffer.asReadOnly();

      try {
         ProtocolUtils.readVarInt(view);
         ProtocolUtils.readUuid(view);
         view.readLong();

         int keyLength = ProtocolUtils.readVarInt(view);
         if (keyLength <= 0 || keyLength > 1024) {
            return false;
         }

         view.skipBytes(keyLength);
         int signatureLength = ProtocolUtils.readVarInt(view);
         if (signatureLength <= 0 || signatureLength > 512) {
            return false;
         }

         view.skipBytes(signatureLength);
         return !view.isReadable();
      } catch (Throwable e) {
         return false;
      }
   }
}
