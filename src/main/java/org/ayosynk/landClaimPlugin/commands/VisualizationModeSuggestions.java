package org.ayosynk.landClaimPlugin.commands;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.papermc.paper.command.brigadier.CommandSourceStack;

import java.util.List;
import java.util.Locale;

/**
 * Brigadier suggestion provider for border visualization modes.
 */
public final class VisualizationModeSuggestions {

    private static final List<String> MODES = List.of("display_entities", "particles", "off");

    private VisualizationModeSuggestions() {
    }

    public static SuggestionProvider<CommandSourceStack> modes() {
        return (ctx, builder) -> {
            String prefix = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (String mode : MODES) {
                if (mode.startsWith(prefix)) {
                    builder.suggest(mode);
                }
            }
            return builder.buildFuture();
        };
    }
}
