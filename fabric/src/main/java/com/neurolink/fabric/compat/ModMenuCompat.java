package com.neurolink.fabric.compat;

import com.neurolink.client.screen.NeuroLinkConfigScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Optional ModMenu integration exposing the native NeuroLink configuration screen.
 */
public final class ModMenuCompat implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return NeuroLinkConfigScreen::new;
    }
}
