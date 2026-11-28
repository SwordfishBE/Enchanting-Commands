package net.enchanting_commands;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;

public interface CommandTreeAccess {
    CommandDispatcher<CommandSourceStack> enchantingCommands$dispatcher();

    void enchantingCommands$refresh();
}
