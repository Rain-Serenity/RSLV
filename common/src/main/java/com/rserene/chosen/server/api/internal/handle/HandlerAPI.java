package com.rserene.chosen.server.api.internal.handle;

import java.util.UUID;
import com.rserene.chosen.server.api.internal.plugin.IPlayer;
import com.rserene.chosen.server.api.internal.util.Pair;
import com.rserene.chosen.server.api.profile.GameProfile;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public interface HandlerAPI {
   /**
    * 玩家进入服务器（LoginEvent）。
    *
    * @return null 表示放行；非 null 表示需要踢出，返回值即踢出消息。
    */
   String pushPlayerJoinGame(UUID var1, String var2);

   void pushPlayerQuitGame(UUID var1);

   void callPlayerJoinGame(IPlayer var1);

   Pair<GameProfile, Integer> getPlayerOnlineProfile(UUID var1);
}
