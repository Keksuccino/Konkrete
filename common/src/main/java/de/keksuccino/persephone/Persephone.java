package de.keksuccino.persephone;

import de.keksuccino.persephone.platform.Services;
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
    	
    }

}
