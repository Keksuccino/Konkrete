package de.keksuccino.persephone;

import de.keksuccino.persephone.condition.conditions.Conditions;
import de.keksuccino.persephone.event.client.ClientEvents;
import de.keksuccino.persephone.networking.PersephonePackets;
import de.keksuccino.persephone.parameter.lookup.ClientLookups;
import de.keksuccino.persephone.parameter.lookup.CommonLookups;
import de.keksuccino.persephone.placeholder.placeholders.Placeholders;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.rendering.glsl.GlslInputTracker;
import de.keksuccino.persephone.rendering.overlay.OverlayHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The main class of Persephone, which registers its own content when the game starts. Other mods only need the constants.
 */
public class Persephone {

	private static final Logger LOGGER = LogManager.getLogger();

	public static final String MOD_ID = "persephone";
	public static final String VERSION = "2.0.0";
	/** The ID of the mod loader, {@code fabric} or {@code neoforge}. */
	public static final String MOD_LOADER = Services.PLATFORM.getPlatformName();

	/** Gets called by the loader modules of Persephone when the game starts. Never call this yourself, mods can use the library without it, and a second call throws an exception. */
	public static void init() {

		if (Services.PLATFORM.isOnClient()) {
			LOGGER.info("[PERSEPHONE] Loading v" + VERSION + " in client-side mode on " + MOD_LOADER.toUpperCase() + "!");
		} else {
			LOGGER.info("[PERSEPHONE] Loading v" + VERSION + " in server-side mode on " + MOD_LOADER.toUpperCase() + "!");
		}

		PersephonePackets.registerAll();
		CommonLookups.registerAll();
		if (Services.PLATFORM.isOnClient()) ClientLookups.registerAll();
		Placeholders.registerAll();
		Conditions.registerAll();
		if (Services.PLATFORM.isOnClient()) ClientEvents.registerAll();
		if (Services.PLATFORM.isOnClient()) GlslInputTracker.startListening();
		if (Services.PLATFORM.isOnClient()) OverlayHooks.startListening();
    	
    }

}
