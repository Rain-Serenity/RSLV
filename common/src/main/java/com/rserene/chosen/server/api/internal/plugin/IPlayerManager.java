package com.rserene.chosen.server.api.internal.plugin;

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public interface IPlayerManager {
   Set<IPlayer> getPlayers(String var1);

   IPlayer getPlayer(UUID var1);

   Set<IPlayer> getOnlinePlayers();
}
