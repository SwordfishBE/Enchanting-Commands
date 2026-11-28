package net.enchanting_commands;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.enchantment.ItemEnchantments;

final class EnchantCommand {
    private EnchantCommand() {}

    static com.mojang.brigadier.tree.LiteralCommandNode<CommandSourceStack> register(
            CommandDispatcher<CommandSourceStack> dispatcher, String name,
            java.util.function.ToIntFunction<CommandSourceStack> reload) {
        if (dispatcher.getRoot().getChild(name) != null) {
            EnchantingCommands.LOGGER.warn("[Enchanting Commands] Command /{} is already registered; choose another enchantCommandString and restart.", name);
            return null;
        }
        return dispatcher.register(Commands.literal(name)
                .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .executes(command -> {
                    reply(command.getSource(), "Usage: /" + name + " list | /" + name + " enchant <enchantment> <0-255> | /" + name + " reload");
                    return 1;
                })
                .then(Commands.literal("reload").executes(command -> reload.applyAsInt(command.getSource())))
                .then(Commands.literal("list").executes(command -> {
                    var registry = command.getSource().getServer().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
                    String enchantments = registry.keySet().stream().map(id ->
                            id.getNamespace().equals("minecraft") ? id.getPath() : id.toString())
                            .sorted().collect(java.util.stream.Collectors.joining(", "));
                    reply(command.getSource(), "Available enchantments: " + enchantments);
                    return 1;
                }))
                .then(Commands.literal("enchant")
                        .then(Commands.argument("enchantment", ResourceArgument.resource(Registries.ENCHANTMENT))
                                .then(Commands.argument("level", IntegerArgument.integer(0, 255))
                                        .executes(command -> {
                                            var source = command.getSource();
                                            var player = source.getPlayerOrException();
                                            var stack = player.getMainHandItem();
                                            if (stack.isEmpty()) {
                                                source.sendFailure(Component.literal("Hold an item in your main hand."));
                                                return 0;
                                            }
                                            var enchantment = ResourceArgument.getResource(command, "enchantment", Registries.ENCHANTMENT);
                                            int level = IntegerArgument.getInteger(command, "level");
                                            var current = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
                                            boolean present = current.getLevel(enchantment) > 0;
                                            if (level == 0 && !present) {
                                                source.sendFailure(Component.literal("This item does not have that enchantment."));
                                                return 0;
                                            }
                                            var updated = new ItemEnchantments.Mutable(current);
                                            updated.set(enchantment, level);
                                            stack.set(DataComponents.ENCHANTMENTS, updated.toImmutable());
                                            player.containerMenu.broadcastChanges();
                                            String id = enchantment.unwrapKey().orElseThrow().identifier().toString();
                                            reply(source, level == 0 ? "Removed " + id + "." : "Set " + id + " to level " + level + ".");
                                            return 1;
                                        })))));
    }

    private static void reply(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
    }
}
