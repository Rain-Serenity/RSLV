package com.rserene.chosen.server.core.command.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.rserene.chosen.server.api.internal.plugin.ISender;
import com.rserene.chosen.server.core.command.CommandHandler;

/** 只保留两个必要指令：/rslv reload 与 /rslv info [玩家]。 */
public class RootCommand {
   private final CommandHandler handler;

   public RootCommand(CommandHandler handler) {
      this.handler = handler;
   }

   public LiteralArgumentBuilder<ISender> register(LiteralArgumentBuilder<ISender> builder) {
      return builder
         .then(this.handler.literal("reload").requires(sender -> sender.hasPermission("command.RSLV.reload")).executes(this::executeReload))
         .then(new MInfoCommand(this.handler).register(this.handler.literal("info")));
   }

   private int executeReload(CommandContext<ISender> context) {
      try {
         CommandHandler.getCore().reload();
         context.getSource().sendMessagePL(CommandHandler.getCore().getLanguageHandler().getMessage("command_message_reloaded"));
      } catch (Exception e) {
         context.getSource().sendMessagePL(CommandHandler.getCore().getLanguageHandler().getMessage("command_error"));
         com.rserene.chosen.server.api.internal.logger.LoggerProvider.getLogger().error("An exception occurred while reloading the plugin.", e);
      }

      return 0;
   }
}
