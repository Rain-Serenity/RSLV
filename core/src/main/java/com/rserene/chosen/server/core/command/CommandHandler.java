package com.rserene.chosen.server.core.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import lombok.Generated;
import com.rserene.chosen.server.api.internal.command.CommandAPI;
import com.rserene.chosen.server.api.internal.logger.LoggerProvider;
import com.rserene.chosen.server.api.internal.plugin.ISender;
import com.rserene.chosen.server.core.command.commands.RootCommand;
import com.rserene.chosen.server.core.main.RSLVCore;

public class CommandHandler implements CommandAPI {
   private static RSLVCore core;
   private final CommandDispatcher<ISender> dispatcher = new CommandDispatcher<>();

   public CommandHandler(RSLVCore core) {
      CommandHandler.core = core;
   }

   public void init() {
      this.dispatcher.register(new RootCommand(this).register(this.literal("RSLV")));
      this.dispatcher.register(new RootCommand(this).register(this.literal("rsl")));
   }

   @Override
   public void execute(ISender sender, String[] args) {
      this.execute(sender, String.join(" ", args));
   }

   @Override
   public void execute(ISender sender, String args) {
      core.getPlugin().getRunServer().getScheduler().submitAsync(() -> {
         try {
            this.dispatcher.execute(args, sender);
         } catch (CommandSyntaxException e) {
            sender.sendMessagePL(e.getRawMessage().getString());
            LoggerProvider.getLogger().debug("An expected exception occurs when the " + args + " command is executed.", e);
         } catch (Exception e) {
            sender.sendMessagePL(core.getLanguageHandler().getMessage("command_error"));
            LoggerProvider.getLogger().error("An exception occurs when the " + args + " command is executed.", e);
         }
      });
   }

   @Override
   public List<String> tabComplete(ISender sender, String[] args) {
      return args.length == 1 ? this.tabComplete(sender, args[0] + " ") : this.tabComplete(sender, String.join(" ", args));
   }

   @Override
   public List<String> tabComplete(ISender sender, String args) {
      if (!sender.hasPermission("command.RSLV.tab.complete")) {
         return Collections.emptyList();
      }

      CompletableFuture<Suggestions> suggestions = this.dispatcher.getCompletionSuggestions(this.dispatcher.parse(args, sender));
      List<String> ret = new ArrayList<>();

      try {
         for (Suggestion suggestion : suggestions.get().getList()) {
            ret.add(suggestion.getText());
         }
      } catch (Exception e) {
         LoggerProvider.getLogger().error("An exception occurred while completing the " + args + " command.", e);
      }

      return ret;
   }

   public final LiteralArgumentBuilder<ISender> literal(String literal) {
      return LiteralArgumentBuilder.literal(literal);
   }

   public final <T> RequiredArgumentBuilder<ISender, T> argument(String name, ArgumentType<T> type) {
      return RequiredArgumentBuilder.argument(name, type);
   }

   public final void requirePlayer(CommandContext<ISender> context) throws CommandSyntaxException {
      if (!context.getSource().isPlayer()) {
         throw UniversalCommandExceptionType.create(core.getLanguageHandler().getMessage("command_message_require_player"));
      }
   }

   @Generated
   public static RSLVCore getCore() {
      return core;
   }
}
