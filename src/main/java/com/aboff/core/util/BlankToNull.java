package com.aboff.core.util;

import tools.jackson.databind.util.StdConverter;

/**
 * Reads blank JSON text as null, so that an emptied form field means "no value". Use it on a
 * field with {@code @JsonDeserialize(converter = BlankToNull.class)}.
 */
public class BlankToNull extends StdConverter<String, String> {

    @Override
    public String convert(String value) {
        return value.isBlank() ? null : value;
    }
}
