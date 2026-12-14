package com.sevatar.neokitsune.ai;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.config.Config;
import com.sevatar.neokitsune.NeoKitsune;
import com.sevatar.neokitsune.entity.custom.Kitsune;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;

@EventBusSubscriber(modid = NeoKitsune.MODID)
public class ChatHandler {

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String text = event.getRawText().trim();
        if (text.isEmpty()) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        // The chat message itself is left alone so everyone still sees what was typed
        server.execute(() -> {
            Kitsune target = findTarget(player, text);
            if (target != null) {
                ChatService.handle(target, player, text);
            }
        });
    }

    /** The nearest Kitsune in range that this player may talk to and (optionally) that was named. */
    @Nullable
    private static Kitsune findTarget(ServerPlayer player, String text) {
        double range = Config.CHAT_RANGE.get();
        boolean requireName = Config.REQUIRE_NAME_MENTION.get();
        double rangeSqr = range * range;

        List<Kitsune> candidates = player.level().getEntitiesOfClass(
                Kitsune.class,
                player.getBoundingBox().inflate(range),
                k -> k.isAlive() && k.distanceToSqr(player) <= rangeSqr && canTalk(k, player));

        Kitsune best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Kitsune k : candidates) {
            if (requireName && !mentions(text, k.getCharacterName())) {
                continue;
            }
            double distance = k.distanceToSqr(player);
            if (distance < bestDistance) {
                best = k;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Owner-only for now; an unowned Kitsune can be talked to by anyone. */
    private static boolean canTalk(Kitsune kitsune, ServerPlayer player) {
        UUID owner = kitsune.getOwnerUUID();
        return owner == null || owner.equals(player.getUUID());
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
