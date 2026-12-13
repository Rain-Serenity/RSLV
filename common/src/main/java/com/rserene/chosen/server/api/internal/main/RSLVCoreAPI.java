package com.rserene.chosen.server.api.internal.main;

import com.rserene.chosen.server.api.internal.auth.AuthAPI;
import com.rserene.chosen.server.api.internal.command.CommandAPI;
import com.rserene.chosen.server.api.internal.handle.HandlerAPI;
import com.rserene.chosen.server.api.internal.language.LanguageAPI;
import com.rserene.chosen.server.api.internal.plugin.IPlugin;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public interface RSLVCoreAPI {
   void load() throws Exception;

   void close() throws Exception;

   /**
    * 核心是否已经进入关闭流程。异步任务在访问数据库之前应当检查此标记。
    */
   boolean isClosed();

   /**
    * 是否对非正版（LittleSkin 等）玩家屏蔽客户端带来的 profile public key。
    * 这类公钥不是该档案签发的，后端 Paper 会以 "Invalid signature for profile public key" 踢人。
    */
   boolean isStripThirdPartyProfileKey();

   /** 该认证服务是否为 Mojang 正版服务。 */
   boolean isOfficialService(int serviceId);

   CommandAPI getCommandHandler();

   LanguageAPI getLanguageHandler();

   AuthAPI getAuthHandler();

   HandlerAPI getPlayerHandler();

   IPlugin getPlugin();
}
