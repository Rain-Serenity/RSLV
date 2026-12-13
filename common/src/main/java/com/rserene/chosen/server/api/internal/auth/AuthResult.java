package com.rserene.chosen.server.api.internal.auth;

import com.rserene.chosen.server.api.profile.GameProfile;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public interface AuthResult {
   GameProfile getResponse();

   String getKickMessage();

   AuthResult.Result getResult();

   enum Result {
      ALLOW,
      DISALLOW,
      ERROR;
   }
}
