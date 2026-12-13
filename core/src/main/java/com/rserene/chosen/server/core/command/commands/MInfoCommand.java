package com.rserene.chosen.server.core.command.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.HashSet;
import java.util.Set;
import com.rserene.chosen.server.api.internal.plugin.IPlayer;
import com.rserene.chosen.server.api.internal.plugin.ISender;
import com.rserene.chosen.server.api.internal.util.Pair;
import com.rserene.chosen.server.api.profile.GameProfile;
import com.rserene.chosen.server.core.command.CommandHandler;
import com.rserene.chosen.server.core.command.argument.OnlinePlayerArgumentType;
import com.rserene.chosen.server.core.configuration.service.BaseServiceConfig;
import com.rserene.chosen.server.core.main.RSLVCore;

/** /rslv info [玩家]：查看某个在线玩家的登录身份。 */
public class MInfoCommand {
   private final CommandHandler handler;

   public MInfoCommand(CommandHandler handler) {
      this.handler = handler;
   }

   public LiteralArgumentBuilder<ISender> register(LiteralArgumentBuilder<ISender> builder) {
      return builder
         .requires(sender -> sender.hasPermission("command.RSLV.current.oneself"))
         .executes(this::executeSelf)
         .then(
            this.handler
               .argument("player", OnlinePlayerArgumentType.players())
               .requires(sender -> sender.hasPermission("command.RSLV.current.other"))
               .executes(this::executeOther)
         );
   }

   private int executeSelf(CommandContext<ISender> context) throws CommandSyntaxException {
      this.handler.requirePlayer(context);
      Set<IPlayer> players = new HashSet<>();
      players.add(context.getSource().getAsPlayer());
      this.send(context.getSource(), players);
      return 0;
   }

   private int executeOther(CommandContext<ISender> context) {
      this.send(context.getSource(), OnlinePlayerArgumentType.getPlayers(context, "player"));
      return 0;
   }

   private void send(ISender sender, Set<IPlayer> players) {
      RSLVCore core = CommandHandler.getCore();
      if (players.size() > 1) {
         sender.sendMessagePL(core.getLanguageHandler().getMessage("command_message_info_multi", new Pair("size", players.size())));
      }

      for (IPlayer player : players) {
         Pair<GameProfile, Integer> profile = core.getPlayerHandler().getPlayerOnlineProfile(player.getUniqueId());
         if (profile == null) {
            sender.sendMessagePL(
               core.getLanguageHandler().getMessage("command_message_info_unknown", new Pair("name", player.getName()), new Pair("uuid", player.getUniqueId()))
            );
            continue;
         }

         BaseServiceConfig serviceConfig = core.getPluginConfig().getServiceIdMap().get(profile.getValue2());
         sender.sendMessagePL(
            core.getLanguageHandler()
               .getMessage(
                  "command_message_info",
                  new Pair("name", player.getName()),
                  new Pair("uuid", player.getUniqueId()),
                  new Pair("service_name", serviceConfig == null ? "?" : serviceConfig.getName()),
                  new Pair("service_id", profile.getValue2()),
                  new Pair("online_name", profile.getValue1().getName()),
                  new Pair("online_uuid", profile.getValue1().getId())
               )
         );
      }
   }
}
