package de.keksuccino.persephone.level;

/**
 * What counts as being in a structure, see {@link StructureUtils}.
 */
public enum StructurePrecision {

    /**
     * The structure goes through the chunk of the position, no matter at which height. So this also finds structures that are only near or below the position, like a mineshaft under the surface.
     * The cheapest one.
     */
    CHUNK,
    /** The position is in the box around the whole structure, which also contains everything between its parts, like the streets and fields around the houses of a village. */
    BOUNDING_BOX,
    /** The position is in the box of one of the parts of the structure, like a single house of a village or a room of a stronghold. */
    PIECE

}
