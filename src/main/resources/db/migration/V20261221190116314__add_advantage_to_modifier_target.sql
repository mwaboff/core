-- Migration: add_advantage_to_modifier_target
-- Created: Mon Dec 21 07:01:16 PM EST 2026

-- Add ADVANTAGE to the allowed modifier targets. It is informational only: advantage is
-- ADD/1 and disadvantage is ADD/-1 on action and reaction rolls, and it is never summed
-- into a stat total. feature_action_steps.modifier_target already allows it.
ALTER TABLE feature_modifiers
    DROP CONSTRAINT chk_feature_modifiers_target,
    ADD CONSTRAINT chk_feature_modifiers_target CHECK (target IN (
        'AGILITY', 'STRENGTH', 'FINESSE', 'INSTINCT', 'PRESENCE', 'KNOWLEDGE',
        'EVASION', 'MAJOR_DAMAGE_THRESHOLD', 'SEVERE_DAMAGE_THRESHOLD',
        'HIT_POINT_MAX', 'STRESS_MAX', 'HOPE_MAX', 'ARMOR_MAX', 'GOLD',
        'ATTACK_ROLL', 'DAMAGE_ROLL', 'PRIMARY_DAMAGE_ROLL', 'ARMOR_SCORE',
        'PROFICIENCY', 'BONUS_DOMAIN_CARD_SELECTIONS', 'BONUS_EXPERIENCE_MODIFIER',
        'ADVANTAGE'
    ));
