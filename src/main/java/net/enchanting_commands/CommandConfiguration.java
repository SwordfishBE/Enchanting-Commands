package net.enchanting_commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.enchanting_commands.mixin.CommandNodeAccessor;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

final class CommandConfiguration {
    private final Path path;
    private volatile String activeName;
    private Registration registration;

    CommandConfiguration(Path path, String initialName) {
        this.path = path;
        this.activeName = initialName;
    }

    void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        bind(dispatcher, activeName);
    }

    private LiteralCommandNode<CommandSourceStack> bind(CommandDispatcher<CommandSourceStack> dispatcher,
            String name) {
        var binding = new Binding(name);
        var node = EnchantCommand.register(dispatcher, name,
                source -> reload(source, dispatcher, binding));
        if (node != null) {
            binding.original = OwnedTree.capture(node);
            registration = new Registration(dispatcher, binding);
        }
        return node;
    }

    void prepareNextServer(String name) {
        activeName = name;
    }

    int reloadFromMenu(net.minecraft.server.MinecraftServer server, net.minecraft.commands.CommandSource output) {
        var current = registration;
        if (current == null || current.dispatcher != ((CommandTreeAccess) server.getCommands()).enchantingCommands$dispatcher()) {
            output.sendSystemMessage(Component.literal("[Enchanting Commands] Config saved. Restart the world to apply the command name."));
            return 0;
        }
        return reload(server.createCommandSourceStack().withSource(output), current.dispatcher, current.binding);
    }

    void releaseServer(net.minecraft.server.MinecraftServer server) {
        if (registration != null && registration.dispatcher == ((CommandTreeAccess) server.getCommands()).enchantingCommands$dispatcher()) registration = null;
    }

    private record Registration(CommandDispatcher<CommandSourceStack> dispatcher,
            Binding binding) {}

    private int reload(CommandSourceStack source, CommandDispatcher<CommandSourceStack> dispatcher,
            Binding binding) {
        String currentName = binding.name;
        final String requestedName;
        try {
            requestedName = ModConfig.read(path);
        } catch (IOException | RuntimeException exception) {
            source.sendFailure(Component.literal("[Enchanting Commands] Config reload failed. Keeping /"
                    + currentName + ". " + exception.getMessage()));
            return 0;
        }
        if (!requestedName.equals(currentName)) {
            // Check before touching the working root: never merge into another mod's command.
            if (dispatcher.getRoot().getChild(requestedName) != null) {
                source.sendFailure(Component.literal("[Enchanting Commands] Config reload failed: /"
                        + requestedName + " is already registered. Keeping /" + currentName + "."));
                return 0;
            }
            var oldRoot = dispatcher.getRoot().getChild(currentName);
            // Other registration callbacks can merge commands into our root after bind().
            // Compare identities and executors recursively before removing any part of it.
            if (binding.original == null || !binding.original.matches(oldRoot)) {
                source.sendFailure(Component.literal("[Enchanting Commands] Config reload failed: /"
                        + currentName + " was extended or replaced by another registration. Keeping /"
                        + currentName + ". Restart the server to apply the new name safely."));
                return 0;
            }
            var replacement = bind(dispatcher, requestedName);
            if (replacement == null) return 0;
            var indexes = (CommandNodeAccessor) dispatcher.getRoot();
            indexes.enchantingCommands$getChildren().remove(currentName, oldRoot);
            indexes.enchantingCommands$getLiterals().remove(currentName, oldRoot);
            var server = source.getServer();
            var tree = (CommandTreeAccess) server.getCommands();
            boolean live = tree.enchantingCommands$dispatcher() == dispatcher;
            if (live) {
                try {
                    tree.enchantingCommands$refresh();
                } catch (RuntimeException exception) {
                    indexes.enchantingCommands$getChildren().remove(requestedName, replacement);
                    indexes.enchantingCommands$getLiterals().remove(requestedName, replacement);
                    dispatcher.getRoot().addChild(oldRoot);
                    registration = new Registration(dispatcher, binding);
                    source.sendFailure(Component.literal("[Enchanting Commands] Could not refresh the command tree. Keeping /" + currentName + "."));
                    EnchantingCommands.LOGGER.warn("[Enchanting Commands] Failed to refresh the command tree", exception);
                    return 0;
                }
            }
            activeName = requestedName;
            if (live) {
                for (var player : server.getPlayerList().getPlayers()) server.getCommands().sendCommands(player);
            }
        }
        source.sendSuccess(() -> Component.literal("[Enchanting Commands] Config reloaded. Active command: /"
                + requestedName + "."), false);
        return 1;
    }

    private static final class Binding {
        private final String name;
        private OwnedTree original;

        private Binding(String name) {
            this.name = name;
        }
    }

    /** Immutable ownership snapshot; Brigadier nodes themselves remain mutable. */
    private record OwnedTree(CommandNode<?> node, Object executor, Map<String, OwnedTree> children) {
        static OwnedTree capture(CommandNode<?> node) {
            var children = new LinkedHashMap<String, OwnedTree>();
            for (var child : node.getChildren()) children.put(child.getName(), capture(child));
            return new OwnedTree(node, node.getCommand(), Map.copyOf(children));
        }

        boolean matches(CommandNode<?> current) {
            if (current != node || current.getCommand() != executor
                    || current.getChildren().size() != children.size()) return false;
            for (var child : children.entrySet()) {
                if (!child.getValue().matches(current.getChild(child.getKey()))) return false;
            }
            return true;
        }
    }
}
