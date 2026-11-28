package net.enchanting_commands.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.enchanting_commands.CommandTreeAccess;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseBox;
import net.minecraft.commands.SuggestionBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Retains the full tree so live config renames can recreate both runtime views. */
@Mixin(Commands.class)
abstract class CommandsMixin implements CommandTreeAccess {
    @Shadow @Final @Mutable private SuggestionBox suggestionBox;
    @Shadow @Final @Mutable private ParseBox parseBox;
    @Unique private CommandDispatcher<CommandSourceStack> enchantingCommands$fullTree;

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/commands/SuggestionBox;fromFullTree(Lcom/mojang/brigadier/CommandDispatcher;)Lnet/minecraft/commands/SuggestionBox;"))
    private CommandDispatcher<CommandSourceStack> enchantingCommands$captureTree(CommandDispatcher<CommandSourceStack> tree) {
        enchantingCommands$fullTree = tree;
        return tree;
    }

    @Override
    public CommandDispatcher<CommandSourceStack> enchantingCommands$dispatcher() {
        return enchantingCommands$fullTree;
    }

    @Override
    public void enchantingCommands$refresh() {
        var suggestions = SuggestionBox.fromFullTree(enchantingCommands$fullTree);
        var parser = ParseBox.fromFullTree(enchantingCommands$fullTree);
        suggestionBox = suggestions;
        parseBox = parser;
    }
}
