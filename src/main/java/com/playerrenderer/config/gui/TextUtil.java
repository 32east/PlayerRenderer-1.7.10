package com.playerrenderer.config.gui;

import java.util.ArrayList;
import java.util.List;

/** Text helpers that need no game, so unit tests can reach them. */
public final class TextUtil {
    private TextUtil() {
    }

    /**
     * Splits on the two characters {@code \n} as well as on real line breaks. 1.7.10 lang files keep the escape
     * as written, so that is what the translated strings contain.
     */
    public static List<String> splitLiteralNewlines(String text) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length() && text.charAt(i + 1) == 'n') {
                parts.add(current.toString());
                current.setLength(0);
                i++;
            } else if (c == '\n') {
                parts.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        parts.add(current.toString());
        return parts;
    }
}
