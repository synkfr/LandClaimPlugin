package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;

/**
 * Modular registration contract for native Paper Brigadier subcommands mounted under {@code /claim}.
 */
public interface LandClaimCommand {

    void register(LiteralArgumentBuilder<CommandSourceStack> claimRoot);
}
