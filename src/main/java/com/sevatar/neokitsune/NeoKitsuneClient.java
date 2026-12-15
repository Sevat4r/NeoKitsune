package com.sevatar.neokitsune;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = NeoKitsune.MODID, dist = Dist.CLIENT)
public class NeoKitsuneClient {
    public NeoKitsuneClient(ModContainer container) {
        // Mods screen > Neo Kitsune > Config. Option labels live in en_us.json.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
