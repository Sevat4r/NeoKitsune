package com.sevatar.neokitsune.network;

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

    private ModNetwork() {
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(SendChatPayload.TYPE, SendChatPayload.STREAM_CODEC, ModNetwork::handleSendChat);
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
        double range = Config.CHAT_RANGE.get();
        double rangeSqr = range * range;

        List<Kitsune> candidates = player.level().getEntitiesOfClass(
                Kitsune.class,
                player.getBoundingBox().inflate(range),
                k -> k.isAlive() && k.distanceToSqr(player) <= rangeSqr && isOwner(k, player));

        Kitsune nearestMentioned = null;
        Kitsune nearest = null;
        for (Kitsune k : candidates) {
            if (nearest == null || k.distanceToSqr(player) < nearest.distanceToSqr(player)) {
                nearest = k;
            }
            if (mentions(text, k.getCharacterName())
                    && (nearestMentioned == null || k.distanceToSqr(player) < nearestMentioned.distanceToSqr(player))) {
                nearestMentioned = k;
            }
        }
        return nearestMentioned != null ? nearestMentioned : nearest;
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
