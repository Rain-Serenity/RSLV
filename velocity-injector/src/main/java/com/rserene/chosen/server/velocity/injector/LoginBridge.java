package com.rserene.chosen.server.velocity.injector;

import com.google.common.primitives.Longs;
import com.velocitypowered.api.proxy.crypto.IdentifiedKey;
import com.velocitypowered.api.util.GameProfile;
import com.velocitypowered.api.util.GameProfile.Property;
import com.velocitypowered.proxy.VelocityServer;
import com.velocitypowered.proxy.connection.MinecraftConnection;
import com.velocitypowered.proxy.connection.client.AuthSessionHandler;
import com.velocitypowered.proxy.connection.client.InitialLoginSessionHandler;
import com.velocitypowered.proxy.connection.client.LoginInboundConnection;
import com.velocitypowered.proxy.crypto.EncryptionUtils;
import com.velocitypowered.proxy.protocol.StateRegistry;
import com.velocitypowered.proxy.protocol.packet.EncryptionResponsePacket;
import com.velocitypowered.proxy.protocol.packet.ServerLoginPacket;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.stream.Collectors;
import com.rserene.chosen.server.api.internal.auth.AuthResult.Result;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.main.RSLVCoreAPI;
import com.rserene.chosen.server.api.internal.util.Pair;
import com.rserene.chosen.server.core.auth.LoginAuthResult;
import net.kyori.adventure.text.Component;

/**
 * 接管 Velocity 的登录加密响应：只替换"鉴权 + 档案"这一步，加密与密钥交换仍交给 Velocity 自己完成。
 *
 * <p>不同 Velocity 版本的登录流程不同，这里全部用反射做能力探测，同一份 jar 可同时跑在 4.2.x / 4.3.x / 4.4.x：
 * <ul>
 *    <li><b>4.4.x + MC 26.4+</b>：走 key exchange。调用 Velocity 私有
 *        {@code handleKeyExchange(packet, login)} 得到 serverId，并让它写入 {@code pendingSessionKeys}；
 *        鉴权完成后按 Velocity 的时序发送 {@code ClientboundApplyOptionsPacket}，
 *        客户端回 {@code ServerboundOptionsApplied} 时由 Velocity 启用会话加密并切到我们的 AuthSessionHandler。</li>
 *    <li><b>4.4.x + 旧客户端</b>：调用 Velocity 私有 {@code handleRsaEncryptionResponse(packet)}，
 *        它自己校验 verify token 并启用 RSA 加密。</li>
 *    <li><b>4.2.x / 4.3.x</b>：没有上面两个方法，回退到内联的 RSA 校验 + {@code enableEncryption}。</li>
 * </ul>
 * 关键兼容点：<b>绝不要求 verify token 非空</b>。MC 26.4 起客户端使用 profile key 登录，
 * Velocity 不再下发非空 verify token，旧的 {@code verify.length == 0} 校验会直接抛
 * {@code IllegalStateException: No EncryptionRequest packet sent yet.} 导致插件失效。
 */
public final class LoginBridge {
   private static final byte[] EMPTY = new byte[0];
   private final RSLVCoreAPI core;
   private Method assertState;
   private Field currentState;
   private Field loginPacketField;
   private Field verifyTokenField;
   private Field serverField;
   private Field inboundField;
   private Field mcConnectionField;
   private Field pendingSessionKeysField;
   private Field pendingAuthSessionHandlerField;
   private Object stateEncryptionRequestSent;
   private Object stateEncryptionResponseReceived;
   private Object stateApplyOptionsSent;
   private Constructor<AuthSessionHandler> authSessionConstructor;
   private Method handleKeyExchangeMethod;
   private Method handleRsaEncryptionResponseMethod;
   private Method responsePublicKeyGetter;
   private Constructor<?> applyOptionsConstructor;
   private boolean keyExchangeSupported;

   public LoginBridge(RSLVCoreAPI core) {
      this.core = core;
   }

   public void initialize() throws ReflectiveOperationException {
      Class<InitialLoginSessionHandler> handlerClass = InitialLoginSessionHandler.class;
      Class<?> loginStateClass = Class.forName(handlerClass.getName() + "$LoginState");
      this.stateEncryptionRequestSent = enumValue(loginStateClass, "ENCRYPTION_REQUEST_SENT");
      this.stateEncryptionResponseReceived = enumValue(loginStateClass, "ENCRYPTION_RESPONSE_RECEIVED");
      this.stateApplyOptionsSent = enumValueOrNull(loginStateClass, "APPLY_OPTIONS_SENT");

      // 状态断言与部分字段属于"可选增强"：拿不到只告警降级，不能因此拦截任何版本的客户端。
      this.assertState = Arrays.stream(handlerClass.getDeclaredMethods())
         .filter(m -> m.getName().equals("assertState") && m.getParameterCount() == 1)
         .findFirst()
         .map(LoginBridge::accessible)
         .orElse(null);

      this.currentState = fieldOrNull(handlerClass, "currentState");
      this.pendingSessionKeysField = fieldOrNull(handlerClass, "pendingSessionKeys");
      this.pendingAuthSessionHandlerField = fieldOrNull(handlerClass, "pendingAuthSessionHandler");
      this.loginPacketField = fieldByType(handlerClass, ServerLoginPacket.class);
      this.serverField = fieldByType(handlerClass, VelocityServer.class);
      this.inboundField = fieldByType(handlerClass, LoginInboundConnection.class);
      this.mcConnectionField = fieldByType(handlerClass, MinecraftConnection.class);
      this.verifyTokenField = fieldByTypeOrNull(handlerClass, byte[].class);
      this.authSessionConstructor = findAuthSessionConstructor();
      this.authSessionConstructor.setAccessible(true);

      this.handleKeyExchangeMethod = methodOrNull(handlerClass, "handleKeyExchange", EncryptionResponsePacket.class, ServerLoginPacket.class);
      this.handleRsaEncryptionResponseMethod = methodOrNull(handlerClass, "handleRsaEncryptionResponse", EncryptionResponsePacket.class);
      this.responsePublicKeyGetter = methodOrNull(EncryptionResponsePacket.class, "getPublicKey");
      this.applyOptionsConstructor = applyOptionsConstructor();
      this.keyExchangeSupported = this.handleKeyExchangeMethod != null
         && this.applyOptionsConstructor != null
         && this.pendingSessionKeysField != null
         && this.pendingAuthSessionHandlerField != null
         && this.stateApplyOptionsSent != null
         && this.currentState != null;

      if (this.handleKeyExchangeMethod != null && !this.keyExchangeSupported) {
         LoggerProvider.getLogger()
            .warn("This Velocity build has a key exchange login flow but RSLV could not resolve all of its parts, MC 26.4+ clients may fail to log in.");
      }

      LoggerProvider.getLogger()
         .info(
            "RSLV login bridge: keyExchange=" + (this.keyExchangeSupported ? "enabled" : "disabled")
               + ", rsaHandler=" + (this.handleRsaEncryptionResponseMethod != null ? "native" : "fallback")
               + ", applyOptions=" + (this.applyOptionsConstructor != null)
         );
   }

   /**
    * 处理客户端的加密响应：拿到 serverId -> 调用 RSLV 鉴权 -> 交回 Velocity 完成后续流程。
    */
   public void handle(InitialLoginSessionHandler handler, EncryptionResponsePacket packet) throws Throwable {
      if (this.assertState != null) {
         this.assertState.invoke(handler, this.stateEncryptionRequestSent);
      }

      if (this.currentState != null) {
         this.currentState.set(handler, this.stateEncryptionResponseReceived);
      }

      ServerLoginPacket login = (ServerLoginPacket)this.loginPacketField.get(handler);
      if (login == null) {
         throw new IllegalStateException("No ServerLogin packet received yet.");
      }

      VelocityServer server = (VelocityServer)this.serverField.get(handler);
      LoginInboundConnection inbound = (LoginInboundConnection)this.inboundField.get(handler);
      MinecraftConnection mcConnection = (MinecraftConnection)this.mcConnectionField.get(handler);

      boolean keyExchange;
      String path;
      String serverId;
      if (this.isKeyExchange(packet)) {
         if (this.handleKeyExchangeMethod == null) {
            throw new IllegalStateException("This client uses the 26.4 key exchange, but the running Velocity build does not support it.");
         }

         // 交给 Velocity 自己派生会话密钥并校验签名，同时写入 pendingSessionKeys。
         serverId = (String)this.handleKeyExchangeMethod.invoke(handler, packet, login);
         keyExchange = true;
         path = "key-exchange";
      } else if (this.handleRsaEncryptionResponseMethod != null) {
         // 4.4.x：该方法内部会校验 verify token 并启用 RSA 加密。
         serverId = (String)this.handleRsaEncryptionResponseMethod.invoke(handler, packet);
         keyExchange = false;
         path = "rsa-native";
      } else {
         serverId = this.legacyVerifyAndEnable(handler, packet, inbound, server, mcConnection);
         keyExchange = false;
         path = "rsa-fallback";
      }

      String username = login.getUsername();
      LoggerProvider.getLogger().debug("Login path of " + username + ": " + path + " (protocol " + mcConnection.getProtocolVersion() + ").");
      String ip = ((InetSocketAddress)mcConnection.getRemoteAddress()).getHostString();

      if (this.core.isClosed() || !this.core.getPlugin().getRunServer().getScheduler().submitAsync(
         () -> this.authenticate(handler, mcConnection, inbound, server, serverId, username, ip, keyExchange)
      )) {
         this.disconnect(inbound, mcConnection);
      }
   }

   private void authenticate(
      InitialLoginSessionHandler loginHandler,
      MinecraftConnection mcConnection,
      LoginInboundConnection inbound,
      VelocityServer server,
      String serverId,
      String username,
      String ip,
      boolean keyExchange
   ) {
      if (this.core.isClosed()) {
         this.disconnect(inbound, mcConnection);
         return;
      }

      LoginAuthResult result;
      try {
         result = (LoginAuthResult)this.core.getAuthHandler().auth(username, serverId, ip);
      } catch (Throwable e) {
         LoggerProvider.getLogger().error("An exception occurred while processing the authentication request.", e);
         this.disconnect(inbound, mcConnection);
         return;
      }

      if (result.getResult() != Result.ALLOW) {
         this.disconnect(inbound, mcConnection, result.getKickMessage());
         return;
      }

      boolean stripProfileKey = this.core.isStripThirdPartyProfileKey()
         && result.getServiceConfig() != null
         && result.getServiceConfig().getServiceType() != com.rserene.chosen.server.api.service.ServiceType.OFFICIAL;

      try {
         mcConnection.getChannel().eventLoop().submit(() -> {
            try {
               this.finishLogin(loginHandler, mcConnection, inbound, server, serverId, result.getResponse(), keyExchange, stripProfileKey);
            } catch (Throwable e) {
               throw new RuntimeException(e);
            }
         }).get();
      } catch (Throwable e) {
         LoggerProvider.getLogger().error("An exception occurred while finishing the login.", e);
         this.disconnect(inbound, mcConnection);
      }
   }

   /**
    * 创建 AuthSessionHandler 并交回 Velocity。
    *
    * <p>26.4+ 的时序：先挂起 AuthSessionHandler、发送 ApplyOptions，等客户端回 ServerboundOptionsApplied
    * 后由 Velocity 启用会话加密并激活它；旧版本直接激活。
    */
   private void finishLogin(
      InitialLoginSessionHandler loginHandler,
      MinecraftConnection mcConnection,
      LoginInboundConnection inbound,
      VelocityServer server,
      String serverId,
      com.rserene.chosen.server.api.profile.GameProfile profile,
      boolean keyExchange,
      boolean stripProfileKey
   ) throws ReflectiveOperationException {
      if (mcConnection.isClosed()) {
         return;
      }

      if (stripProfileKey) {
         // 外置登录客户端带来的 profile key 不属于该档案，转发给后端只会被 Paper 判为签名无效。
         inbound.setPlayerKey(null);
      }

      AuthSessionHandler authSessionHandler = this.createAuthHandler(server, inbound, profile, serverId);
      if (keyExchange && this.keyExchangeSupported) {
         this.pendingAuthSessionHandlerField.set(loginHandler, authSessionHandler);
         this.currentState.set(loginHandler, this.stateApplyOptionsSent);
         mcConnection.write(this.applyOptionsConstructor.newInstance((byte)1));
      } else {
         mcConnection.setActiveSessionHandler(StateRegistry.LOGIN, authSessionHandler);
      }
   }

   private AuthSessionHandler createAuthHandler(
      VelocityServer server, LoginInboundConnection inbound, com.rserene.chosen.server.api.profile.GameProfile profile, String serverId
   ) throws ReflectiveOperationException {
      GameProfile velocityProfile = new GameProfile(
         profile.getId(),
         profile.getName(),
         profile.getPropertyMap().values().stream().map(p -> new Property(p.getName(), p.getValue(), p.getSignature())).collect(Collectors.toList())
      );

      if (this.authSessionConstructor.getParameterCount() == 5) {
         return this.authSessionConstructor.newInstance(server, inbound, velocityProfile, true, serverId);
      }

      return this.authSessionConstructor.newInstance(server, inbound, velocityProfile, true);
   }

   /** 4.2.x / 4.3.x 的兜底路径：校验客户端证明、解密共享密钥并启用加密。 */
   private String legacyVerifyAndEnable(
      InitialLoginSessionHandler handler,
      EncryptionResponsePacket packet,
      LoginInboundConnection inbound,
      VelocityServer server,
      MinecraftConnection mcConnection
   ) throws GeneralSecurityException, ReflectiveOperationException {
      byte[] verifyToken = this.verifyTokenField == null ? null : (byte[])this.verifyTokenField.get(handler);
      KeyPair keyPair = server.getServerKeyPair();
      this.verifyClientProof(inbound, packet, verifyToken, keyPair);

      byte[] sharedSecret = EncryptionUtils.decryptRsa(keyPair, packet.getSharedSecret());
      mcConnection.enableEncryption(sharedSecret);
      return EncryptionUtils.generateServerId(sharedSecret, keyPair.getPublic());
   }

   /**
    * 校验客户端确实收到了加密请求。
    *
    * <p>持有 IdentifiedKey 的客户端用 profile key 对 "verifyToken + salt" 签名；
    * 老客户端比较 RSA 解密后的 token。verify token 为空时跳过比较（MC 26.4 起不再下发非空 token）。
    */
   private void verifyClientProof(LoginInboundConnection inbound, EncryptionResponsePacket packet, byte[] verifyToken, KeyPair keyPair)
      throws GeneralSecurityException {
      byte[] token = verifyToken == null ? EMPTY : verifyToken;
      IdentifiedKey playerKey = inbound.getIdentifiedKey();
      if (playerKey != null) {
         if (!playerKey.verifyDataSignature(packet.getVerifyToken(), new byte[][]{token, Longs.toByteArray(saltOf(packet))})) {
            throw new GeneralSecurityException("Invalid client public signature.");
         }

         return;
      }

      if (token.length == 0) {
         LoggerProvider.getLogger().debug("The verify token is empty, the token comparison is skipped.");
         return;
      }

      byte[] decrypted = EncryptionUtils.decryptRsa(keyPair, packet.getVerifyToken());
      if (!MessageDigest.isEqual(token, decrypted)) {
         throw new GeneralSecurityException("Unable to successfully decrypt the verification token.");
      }
   }

   /** 部分协议版本/客户端不会携带 salt，读取失败时按 0 处理，避免旧客户端被误拦截。 */
   private static long saltOf(EncryptionResponsePacket packet) {
      try {
         return packet.getSalt();
      } catch (Throwable e) {
         return 0L;
      }
   }

   /** 26.4+ 的客户端会在加密响应里带上自己的公钥，旧客户端没有这个字段。 */
   private boolean isKeyExchange(EncryptionResponsePacket packet) {
      if (this.responsePublicKeyGetter == null) {
         return false;
      }

      try {
         return this.responsePublicKeyGetter.invoke(packet) != null;
      } catch (Throwable e) {
         return false;
      }
   }

   private void disconnect(LoginInboundConnection inbound, MinecraftConnection mcConnection) {
      this.disconnect(inbound, mcConnection, this.core.getLanguageHandler().getMessage("auth_server_closing", new Pair[0]));
   }

   private void disconnect(LoginInboundConnection inbound, MinecraftConnection mcConnection, String message) {
      try {
         inbound.disconnect(Component.text(message));
      } catch (Throwable e) {
         LoggerProvider.getLogger().debug("Unable to disconnect the inbound connection.", e);
      }

      try {
         mcConnection.close(true);
      } catch (Throwable e) {
         LoggerProvider.getLogger().debug("Unable to close the minecraft connection.", e);
      }
   }

   /** 处理登录请求失败时的兜底：断开玩家连接，避免连接卡在半登录状态。 */
   public void fail(InitialLoginSessionHandler handler) {
      try {
         this.disconnect((LoginInboundConnection)this.inboundField.get(handler), (MinecraftConnection)this.mcConnectionField.get(handler));
      } catch (Throwable e) {
         LoggerProvider.getLogger().debug("Unable to close the login connection.", e);
      }
   }

   private static Constructor<AuthSessionHandler> findAuthSessionConstructor() throws NoSuchMethodException {
      try {
         return AuthSessionHandler.class.getDeclaredConstructor(VelocityServer.class, LoginInboundConnection.class, GameProfile.class, boolean.class, String.class);
      } catch (NoSuchMethodException ignored) {
         return AuthSessionHandler.class.getDeclaredConstructor(VelocityServer.class, LoginInboundConnection.class, GameProfile.class, boolean.class);
      }
   }

   /** 26.4+ 的选项应用包；旧版本不存在，返回 null 即走旧流程。 */
   private static Constructor<?> applyOptionsConstructor() {
      try {
         return Class.forName("com.velocitypowered.proxy.protocol.packet.ClientboundApplyOptionsPacket").getDeclaredConstructor(byte.class);
      } catch (Throwable e) {
         return null;
      }
   }

   private static Field fieldByType(Class<?> owner, Class<?> type) throws NoSuchFieldException {
      return Arrays.stream(owner.getDeclaredFields())
         .filter(f -> f.getType() == type)
         .findFirst()
         .map(LoginBridge::accessible)
         .orElseThrow(() -> new NoSuchFieldException(owner.getName() + " -> " + type.getName()));
   }

   private static Field fieldByTypeOrNull(Class<?> owner, Class<?> type) {
      try {
         return fieldByType(owner, type);
      } catch (NoSuchFieldException e) {
         return null;
      }
   }

   private static Field fieldOrNull(Class<?> owner, String name) {
      try {
         return accessible(owner.getDeclaredField(name));
      } catch (NoSuchFieldException e) {
         return null;
      }
   }

   private static Method methodOrNull(Class<?> owner, String name, Class<?>... parameterTypes) {
      try {
         return accessible(owner.getDeclaredMethod(name, parameterTypes));
      } catch (NoSuchMethodException e) {
         return null;
      }
   }

   private static <T extends AccessibleObject> T accessible(T object) {
      object.setAccessible(true);
      return object;
   }

   private static Object enumValue(Class<?> enumClass, String name) {
      Object value = enumValueOrNull(enumClass, name);
      if (value == null) {
         throw new IllegalArgumentException(enumClass.getName() + " -> " + name);
      }

      return value;
   }

   private static Object enumValueOrNull(Class<?> enumClass, String name) {
      for (Object constant : enumClass.getEnumConstants()) {
         if (((Enum<?>)constant).name().equals(name)) {
            return constant;
         }
      }

      return null;
   }
}
