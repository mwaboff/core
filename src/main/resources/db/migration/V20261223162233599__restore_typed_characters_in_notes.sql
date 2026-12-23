-- Migration: restore_typed_characters_in_notes
--
-- Notes used to be cleaned as HTML before they were stored, which wrote <, >, a non-breaking space
-- and & as &lt;, &gt;, &nbsp; and &amp;. They are now stored as typed, so turn the old ones back.
--
-- &amp; comes last, so that each text is turned back once: a stored "&amp;lt;" becomes "&lt;", not "<".
-- A "&lt;" typed on purpose was stored just like a typed "<", so it becomes "<" too.
-- Only the text changes. The modified dates and campaigns.gm_notes_version stay as they are.

UPDATE campaigns
SET gm_notes = replace(replace(replace(replace(gm_notes, '&lt;', '<'), '&gt;', '>'), '&nbsp;', chr(160)), '&amp;', '&')
WHERE gm_notes ~ '&(lt|gt|nbsp|amp);';

UPDATE character_sheets
SET notes = replace(replace(replace(replace(notes, '&lt;', '<'), '&gt;', '>'), '&nbsp;', chr(160)), '&amp;', '&')
WHERE notes ~ '&(lt|gt|nbsp|amp);';

UPDATE countdowns
SET note = replace(replace(replace(replace(note, '&lt;', '<'), '&gt;', '>'), '&nbsp;', chr(160)), '&amp;', '&')
WHERE note ~ '&(lt|gt|nbsp|amp);';

UPDATE encounter_run_adversaries
SET note = replace(replace(replace(replace(note, '&lt;', '<'), '&gt;', '>'), '&nbsp;', chr(160)), '&amp;', '&')
WHERE note ~ '&(lt|gt|nbsp|amp);';
