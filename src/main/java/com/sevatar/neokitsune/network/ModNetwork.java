package com.sevatar.neokitsune.network;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.ai.ChatService;
import com.sevatar.neokitsune.config.Config;
import com.sevatar.neokitsune.entity.custom.Kitsune;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

@EventBusSubscriber(modid = NeoKitsune.MODID)
public final class ModNetwork {

    // Whole-phrase, case-insensitive; same ASCII word boundaries as mentions()
    private static final Pattern GROUP_ADDRESS = Pattern.compile(
            "(?<![A-Za-z0-9])(everyone|everybody|all of you|you all|y'all)(?![A-Za-z0-9])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Messages starting with this are roleplay actions, e.g. "!hugs Aoi". */
    private static final String ACTION_PREFIX = "!";

    private ModNetwork() {
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        // "2": pack sync added. Both sides must run the same mod version.
        event.registrar("2")
                .playToServer(SendChatPayload.TYPE, SendChatPayload.STREAM_CODEC, ModNetwork::handleSendChat)
                // Client-only handlers; the dedicated server never calls them, so the class never loads there
                .playToClient(SyncPacksBeginPayload.TYPE, SyncPacksBeginPayload.STREAM_CODEC,
                        (payload, context) -> com.sevatar.neokitsune.client.ClientPackSync.handleBegin(payload, context))
                .playToClient(SyncPackPayload.TYPE, SyncPackPayload.STREAM_CODEC,
                        (payload, context) -> com.sevatar.neokitsune.client.ClientPackSync.handlePack(payload, context));
    }

    // Runs on the network thread; game logic goes through enqueueWork onto the server thread
    private static void handleSendChat(SendChatPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            String text = payload.text().trim();
            if (text.isEmpty()) {
                return;
            }
            // "!gave a cake to Aoi": a roleplay action, not speech. Only she reacts; nothing changes in game.
            if (text.startsWith(ACTION_PREFIX)) {
                String action = text.substring(ACTION_PREFIX.length()).trim();
                if (action.isEmpty()) {
                    return;
                }
                Kitsune target = findTarget(player, action);
                if (target == null) {
                    player.sendSystemMessage(Component.translatable("message.neokitsune.no_listener")
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                    return;
                }
                player.sendSystemMessage(Component.translatable("message.neokitsune.action",
                        player.getName().getString(), action).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                ChatService.handleAction(target, player, action);
                return;
            }
            if (isGroupAddress(text)) {
                List<Kitsune> all = findOwnedInRange(player);
                if (all.size() >= 2) {
                    player.sendSystemMessage(ChatService.whisperTo("everyone", text));
                    ChatService.handleGroup(all, player, text);
                    return;
                }
            }
            Kitsune target = findTarget(player, text);
            if (target == null) {
                player.sendSystemMessage(Component.translatable("message.neokitsune.no_listener")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                return;
            }
            player.sendSystemMessage(ChatService.whisperTo(target.getCharacterName(), text));
            ChatService.handle(target, player, text);
        });
    }

    /**
     * The player's own companion whose name is mentioned in the text (nearest if several),
     * otherwise the nearest of the player's own companions in range.
     */
    @Nullable
    private static Kitsune findTarget(ServerPlayer player, String text) {
        List<Kitsune> candidates = findOwnedInRange(player);
        // Sorted nearest first, so the first match is the nearest one
        // Configured names remain authoritative.
        for (Kitsune k : candidates) {
            if (mentions(text, k.getCharacterName())) {
                return k;
            }
        }
        // A nickname becomes routable only after MemoryStore has reinforced it at least twice.
        for (Kitsune k : candidates) {
            for (String nickname : k.getMemoryStore().establishedNicknames()) {
                if (mentions(text, nickname)) {
                    return k;
                }
            }
        }
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    /** The player's own living companions within chat range, nearest first. */
    private static List<Kitsune> findOwnedInRange(ServerPlayer player) {
        double range = Config.CHAT_RANGE.get();
        double rangeSqr = range * range;

        List<Kitsune> candidates = new ArrayList<>(player.level().getEntitiesOfClass(
                Kitsune.class,
                player.getBoundingBox().inflate(range),
                k -> k.isAlive() && k.distanceToSqr(player) <= rangeSqr && isOwner(k, player)));
        candidates.sort(Comparator.comparingDouble(k -> k.distanceToSqr(player)));
        return candidates;
    }

    /** "everyone, stop", "all of you follow me", ... */
    private static boolean isGroupAddress(String text) {
        return GROUP_ADDRESS.matcher(text).find();
    }

    /** Only owners can talk for now; ownership transfer comes later. */
    private static boolean isOwner(Kitsune kitsune, ServerPlayer player) {
        UUID owner = kitsune.getOwnerUUID();
        return owner != null && owner.equals(player.getUUID());
    }

    /** Case-insensitive whole-name match. Only ASCII letters/digits count as word characters,
     *  so names still match next to Japanese or other non-ASCII text. */
    private static boolean mentions(String text, String name) {
        if (name.isBlank()) {
            return false;
        }
        Pattern pattern = Pattern.compile(
                "(?<![A-Za-z0-9])" + Pattern.quote(name) + "(?![A-Za-z0-9])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        return pattern.matcher(text).find();
    }
}
