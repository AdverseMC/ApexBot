package dev.apexbot.gui;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** The configure button in Mod Menu. Only loaded if Mod Menu is installed, so nothing else may refer to this class. */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return SettingsScreen::ofThisComputer;
	}
}
