package com.sevatar.neokitsune.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletableFuture;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.config.Config;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.entity.custom.Kitsune;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ChatService {

    private static final int MAX_INPUT_CHARS = 500;

    private ChatService() {
    }

    /** Must be called on the server thread. */
    public static void handle(Kitsune kitsune, ServerPlayer player, String playerText) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }

        ChatSession session = kitsune.getChatSession();
        String name = kitsune.getCharacterName();

        if (session.isBusy()) {
            player.sendSystemMessage(Component.literal("<" + name + "> ...")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }

        String text = playerText.length() > MAX_INPUT_CHARS
                ? playerText.substring(0, MAX_INPUT_CHARS)
                : playerText;

        session.setBusy(true);

        classifySignals(text, session.lastReply(), name).whenComplete((signals, error) -> server.execute(() -> {
            showDisableNotice(player);
            if (kitsune.isRemoved()) {
                session.setBusy(false);
                return;
            }
            Signals result = signals != null ? signals : new Signals(Intent.NONE, Emotion.NONE);
            String note = kitsune.applyIntent(result.intent(), player);
            kitsune.reactToPlayerEmotion(result.emotion(), player);
            if (result.intent() != Intent.NONE) {
                NeoKitsune.LOGGER.debug("Intent {} -> {} is now {}", result.intent(), name, kitsune.getCommand());
            }
            sendChat(kitsune, player, text, note);
        }));        ChatSession session = primary.getChatSession();
        String primaryName = primary.getCharacterName();
        if (session.isBusy()) {
            player.sendSystemMessage(Component.literal("<" + primaryName + "> ...")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }

        String text = playerText.length() > MAX_INPUT_CHARS
                ? playerText.substring(0, MAX_INPUT_CHARS)
                : playerText;
        session.setBusy(true);

        classifySignals(text, session.lastReply(), primaryName).whenComplete((signals, error) -> server.execute(() -> {
            showDisableNotice(player);
            Signals result = signals != null ? signals : new Signals(Intent.NONE, Emotion.NONE);
            Intent applied = result.intent();

            List<String> others = new ArrayList<>();
            for (int i = 1; i < kitsunes.size(); i++) {
                Kitsune k = kitsunes.get(i);
                if (k.isRemoved()) {
                    continue;
                }
                if (applied != Intent.NONE) {
                    k.applyIntent(applied, player);
                    boolean obeyed = k.followsOrder(applied);
                    if (obeyed) {
                        others.add(k.getCharacterName());
                    }
                    String key = obeyed
                            ? "message.neokitsune.group." + applied.name().toLowerCase(Locale.ROOT)
                            : "message.neokitsune.group.refused";
                    player.sendSystemMessage(Component.translatable(key, k.getCharacterName())
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                }
                k.reactToPlayerEmotion(result.emotion(), player);
            }
            if (applied != Intent.NONE) {
                NeoKitsune.LOGGER.debug("Group intent {} applied to {} companions", applied, others.size() + 1);
            }

            if (primary.isRemoved()) {
                session.setBusy(false);
                return;
            }
            String note = primary.applyIntent(applied, player);
            primary.reactToPlayerEmotion(result.emotion(), player);
            if (note != null && !others.isEmpty() && primary.followsOrder(applied)) {
                note += " The other companions nearby (" + String.join(", ", others) + ") did the same.";
            }
            sendChat(primary, player, text, note);
        }));
