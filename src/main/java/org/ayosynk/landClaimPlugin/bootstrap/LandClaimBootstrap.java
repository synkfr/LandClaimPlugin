package org.ayosynk.landClaimPlugin.bootstrap;

import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.ayosynk.landClaimPlugin.commands.CommandHandler;

/**
 * Paper {@link PluginBootstrap} entry point registering native Brigadier commands
 * on {@link LifecycleEvents#COMMANDS} so Paper/Folia clients get syntax trees,
 * permission-gated nodes, and reload-safe registration without Cloud shading.
 */
public final class LandClaimBootstrap implements PluginBootstrap {

    @Override
    public void bootstrap(BootstrapContext context) {
        context.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Commands registrar = event.registrar();
            CommandHandler.registerCommands(registrar, context.getConfiguration());
        });
    }
}
