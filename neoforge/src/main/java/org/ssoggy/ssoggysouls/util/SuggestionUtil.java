package org.ssoggy.ssoggysouls.util;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestLiteralString;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Command-suggestion helpers for the Minecraft 26.4 command graph. Every suggestion
 * provider attached to an argument must be wrapped in a serializable vanilla provider
 * ({@link SuggestLiteralString} or an {@link ServerOnlyCustomSuggestion}).
 */
public final class SuggestionUtil {
    private SuggestionUtil() {
    }

    public static CompletableFuture<Suggestions> suggest(Iterable<String> candidates, SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        for (String candidate : candidates) {
            if (SuggestionContext.matchesSubStr(remaining, candidate.toLowerCase(Locale.ROOT))) {
                builder.suggest(candidate);
            }
        }
        return builder.buildFuture();
    }

    public static CompletableFuture<Suggestions> suggest(Stream<String> candidates, SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        candidates.forEach(candidate -> {
            if (SuggestionContext.matchesSubStr(remaining, candidate.toLowerCase(Locale.ROOT))) {
                builder.suggest(candidate);
            }
        });
        return builder.buildFuture();
    }

    /** Fixed choices that are serialized once and sent to the client with the command tree. */
    public static SuggestionProvider<CommandSourceStack> literals(String... candidates) {
        return SuggestLiteralString.suggestLiteral(candidates);
    }

    /** Fixed choices computed at registration time (still serialized with the command tree). */
    public static SuggestionProvider<CommandSourceStack> literals(java.util.Collection<String> candidates) {
        return new SuggestLiteralString(List.copyOf(candidates)).toBrigadier();
    }

    /** Dynamic choices computed on the server whenever the client asks for suggestions. */
    public static SuggestionProvider<CommandSourceStack> serverOnly(Function<MinecraftServer, Iterable<String>> candidates) {
        return SuggestionProviders.serverOnly((server, context, builder) -> suggest(candidates.apply(server), builder));
    }

    /**
     * A dynamic suggestion that also depends on earlier arguments in the command.
     */
    public interface ServerSuggestion {
        CompletableFuture<Suggestions> suggest(MinecraftServer server,
                                               CommandContext<? extends SuggestionContext> context,
                                               SuggestionsBuilder builder);
    }

    public static SuggestionProvider<CommandSourceStack> serverOnly(ServerSuggestion suggestion) {
        return SuggestionProviders.serverOnly(suggestion::suggest);
    }
}
