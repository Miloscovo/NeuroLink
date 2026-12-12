package com.neurolink.client.compat;

import com.neurolink.client.screen.NeuroLinkConfigScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Optional ModMenu integration entrypoint.
 * Never referenced directly by main or client initialization so NeuroLink runs seamlessly without ModMenu installed.
 */
public final class ModMenuCompat implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return NeuroLinkConfigScreen::new;
    }
}
