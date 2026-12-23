package cc.aabss.eventutils.commands;

import cc.aabss.eventutils.EventUtils;
import cc.aabss.eventutils.config.Group;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import cc.aabss.eventutils.versioning.VersionedGameProfile;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;


public class GroupCmd extends EUCommand {
    public GroupCmd(@NotNull EventUtils mod) {
        super(mod);
    }

    @Override @NotNull
    public LiteralCommandNode<FabricClientCommandSource> build() {
        return ClientCommandManager
                .literal("group")
                .then(ClientCommandManager.argument("group", StringArgumentType.string())
                        .suggests(this::suggestGroups)
                        .then(ClientCommandManager.literal("add")
                                .then(ClientCommandManager.argument("username", StringArgumentType.word())
                                        .suggests(this::suggestOnlinePlayers)
                                        .executes(context -> {
                                            modify(context, true);
                                            return 0;
                                        })))
                        .then(ClientCommandManager.literal("remove")
                                .then(ClientCommandManager.argument("username", StringArgumentType.word())
                                        .suggests(this::suggestGroupMembersAndOnline)
                                        .executes(context -> {
                                            modify(context, false);
                                            return 0;
                                        }))))
                .build();
    }

    private void modify(@NotNull CommandContext<FabricClientCommandSource> context, boolean add) {
        final String groupName = StringArgumentType.getString(context, "group");
        final String username = StringArgumentType.getString(context, "username");
        final Group group = mod.config.groups.getByName(groupName);
        if (group == null) {
            context.getSource().sendError(Component.literal("Group not found: " + groupName));
            return;
        }

        final String normalized = username.toLowerCase(Locale.ROOT);
        boolean changed;
        if (add) {
            changed = group.getPlayers().add(normalized);
        } else {
            changed = group.getPlayers().remove(normalized);
        }

        if (!changed) {
            context.getSource().sendError(Component.literal((add ? "Player already in group: " : "Player not in group: ") + username));
            return;
        }

        // Re-apply normalization/ordering through setter and persist
        group.setPlayers(group.getPlayers());
        mod.config.save();
        context.getSource().sendFeedback(Component.literal((add ? "Added " : "Removed ") + username + (add ? " to " : " from ") + group.getName()));
    }

    @NotNull
    private CompletableFuture<Suggestions> suggestGroups(@NotNull CommandContext<FabricClientCommandSource> context, @NotNull SuggestionsBuilder builder) {
        final String remaining = builder.getRemainingLowerCase();
        for (final Group group : mod.config.groups.groups) {
            final String name = group.getName();
            if (name.toLowerCase(Locale.ROOT).startsWith(remaining)) {
                builder.suggest(name.contains(" ") ? "\"" + name + "\"" : name);
            }
        }
        return builder.buildFuture();
    }

    @NotNull
    private CompletableFuture<Suggestions> suggestOnlinePlayers(@NotNull CommandContext<FabricClientCommandSource> context, @NotNull SuggestionsBuilder builder) {
        suggestOnline(builder);
        return builder.buildFuture();
    }

    @NotNull
    private CompletableFuture<Suggestions> suggestGroupMembersAndOnline(@NotNull CommandContext<FabricClientCommandSource> context, @NotNull SuggestionsBuilder builder) {
        final String groupName;
        try {
            groupName = StringArgumentType.getString(context, "group");
        } catch (final Exception e) {
            suggestOnline(builder);
            return builder.buildFuture();
        }
        final Group group = mod.config.groups.getByName(groupName);
        final String remaining = builder.getRemainingLowerCase();
        if (group != null) {
            for (final String player : group.getPlayers()) {
                if (player.startsWith(remaining)) builder.suggest(player);
            }
        }
        suggestOnline(builder);
        return builder.buildFuture();
    }

    private static void suggestOnline(@NotNull SuggestionsBuilder builder) {
        final Minecraft client = Minecraft.getInstance();
        final ClientPacketListener connection = client.getConnection();
        if (connection == null) return;
        final String remaining = builder.getRemainingLowerCase();
        for (final PlayerInfo info : connection.getOnlinePlayers()) {
            final String name = new VersionedGameProfile(info.getProfile()).getName();
            if (name != null && name.toLowerCase(Locale.ROOT).startsWith(remaining)) builder.suggest(name);
        }
    }
}
