package com.sevatar.neokitsune.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.ai.Intent;
import com.sevatar.neokitsune.ai.IntentClassifier;
import com.sevatar.neokitsune.ai.Emotion;
import com.sevatar.neokitsune.ai.EmotionClassifier;
import com.sevatar.neokitsune.config.Config;
import com.sevatar.neokitsune.pack.PackManager;
import com.sevatar.neokitsune.pack.PackSync;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /neokitsune reload [packs|intent|emotion]
 *
 * FML re-reads the toml when it changes on disk; config reload re-enables both classifiers.
 * The explicit reload subcommands also test the configured model endpoint.
 */
@EventBusSubscriber(modid = NeoKitsune.MODID)
public final class ModCommands {

    private ModCommands() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("neokitsune")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("reload")
                        .executes(ctx -> reloadPacks(ctx) + reloadIntent(ctx) + reloadEmotion(ctx))
                        .then(Commands.literal("packs").executes(ModCommands::reloadPacks))
                        .then(Commands.literal("intent").executes(ModCommands::reloadIntent))
                        .then(Commands.literal("emotion").executes(ModCommands::reloadEmotion))));
    }

    private static int reloadPacks(CommandContext<CommandSourceStack> ctx) {
        PackManager.reload();
        var ids = PackManager.ids();
        ctx.getSource().sendSuccess(() -> Component.literal(
                "Reloaded " + ids.size() + " kitsune pack(s): " + ids), true);
        int synced = PackSync.sendToAll(ctx.getSource().getServer());
        if (ctx.getSource().getServer().isDedicatedServer()) {
            ctx.getSource().sendSuccess(() -> Component.literal("Packs synced to " + synced + " player(s)")
                    .withStyle(ChatFormatting.GRAY), false);
        }
        return 1;
    }

    private static int reloadIntent(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        IntentClassifier.reset();

        String model = Config.INTENT_MODEL.get();
        if (model.isBlank()) {
            source.sendSuccess(() -> Component.literal("Intent detection is off (intentModel is empty)")
                    .withStyle(ChatFormatting.GRAY), false);
            return 1;
        }

        source.sendSuccess(() -> Component.literal("Checking intent model '" + model + "'..."), false);
        IntentClassifier.classify("hello").thenAccept(intent -> server.execute(() -> report(source, model, intent)));
        return 1;
    }

    private static int reloadEmotion(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        EmotionClassifier.reset();

        String model = Config.EMOTION_MODEL.get();
        if (model.isBlank()) {
            source.sendSuccess(() -> Component.literal("Emotion detection is off (emotionModel is empty)")
                    .withStyle(ChatFormatting.GRAY), false);
            return 1;
        }

        source.sendSuccess(() -> Component.literal("Checking emotion model '" + model + "'..."), false);
        EmotionClassifier.classify("hello")
                .thenAccept(emotion -> server.execute(() -> reportEmotion(source, model, emotion)));
        return 1;
    }

    private static void reportEmotion(CommandSourceStack source, String model, Emotion emotion) {
        // Consume the notice here so the next chat message doesn't repeat it
        String reason = EmotionClassifier.takeNotice();
        if (EmotionClassifier.isDisabled()) {
            source.sendFailure(Component.literal("Emotion model '" + model + "' failed: "
                    + (reason != null ? reason : "unknown error") + ". Emotion detection disabled"));
        } else {
            source.sendSuccess(() -> Component.literal("Emotion model '" + model + "' OK (test answer: "
                    + emotion.name().toLowerCase(java.util.Locale.ROOT) + ")")
                    .withStyle(ChatFormatting.GREEN), false);
        }
    }

    private static void report(CommandSourceStack source, String model, Intent intent) {
        // Consume the notice here so the next chat message doesn't repeat it
        String reason = IntentClassifier.takeNotice();
        if (IntentClassifier.isDisabled()) {
            source.sendFailure(Component.literal("Intent model '" + model + "' failed: "
                    + (reason != null ? reason : "unknown error") + ". Intent detection disabled"));
        } else {
            source.sendSuccess(() -> Component.literal("Intent model '" + model + "' OK (test answer: "
                    + intent.name().toLowerCase(java.util.Locale.ROOT) + ")").withStyle(ChatFormatting.GREEN), false);
        }
    }
}
