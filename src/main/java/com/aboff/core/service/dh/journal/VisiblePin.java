package com.aboff.core.service.dh.journal;

import com.aboff.core.model.enums.JournalPinSign;

/**
 * A pin on a {@link VisiblePage}.
 *
 * @param id the ID of the pin
 * @param x its place from the left, 0 to 1
 * @param y its place from the top, 0 to 1
 * @param label its name, or null
 * @param sign what it looks like
 * @param linkPageId the page it leads to, null if there is none or the viewer may not see that page
 * @param audience who the pin is for, among those who have the page
 */
record VisiblePin(String id, double x, double y, String label, JournalPinSign sign, String linkPageId,
                  JournalAudience audience) {
}
