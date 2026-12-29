package de.keksuccino.persephone;

import de.keksuccino.persephone.networking.PersephonePackets;
import de.keksuccino.persephone.parameter.lookup.ClientLookups;
import de.keksuccino.persephone.parameter.lookup.CommonLookups;
import de.keksuccino.persephone.placeholder.placeholders.Placeholders;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.rendering.glsl.GlslInputTracker;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class Persephone {

	private static final Logger LOGGER = LogManager.getLogger();

	public static final String MOD_ID = "persephone";
	public static final String VERSION = "2.0.0";
	public static final String MOD_LOADER = Services.PLATFORM.getPlatformName();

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
		if (Services.PLATFORM.isOnClient()) GlslInputTracker.startListening();
    	
    }

}
