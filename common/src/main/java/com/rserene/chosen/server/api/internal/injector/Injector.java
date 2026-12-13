package com.rserene.chosen.server.api.internal.injector;

import com.rserene.chosen.server.api.internal.main.RSLVCoreAPI;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Internal
public interface Injector {
   void inject(RSLVCoreAPI var1) throws Throwable;
}
