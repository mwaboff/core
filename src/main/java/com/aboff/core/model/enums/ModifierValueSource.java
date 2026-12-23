package com.aboff.core.model.enums;

/**
 * A stat a {@code MODIFY_STAT} step reads its value from when that value is not a fixed number.
 * The client works the number out from the character sheet.
 */
public enum ModifierValueSource {

    /** Half the character's Agility, rounded up. */
    HALF_AGILITY,

    /** The trait the character's subclass uses for Spellcast Rolls. */
    SPELLCAST_TRAIT,

    /** The character's Proficiency. */
    PROFICIENCY,

    /** How many Stress the character has marked. */
    STRESS_MARKED
}
