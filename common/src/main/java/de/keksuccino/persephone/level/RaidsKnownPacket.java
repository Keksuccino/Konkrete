package de.keksuccino.persephone.level;

/**
 * Tells a client that asked for raids that it knows about all raids that the player is in right now. Without this, it couldn't tell "no raid" from "no answer yet".
 */
record RaidsKnownPacket() {
}
