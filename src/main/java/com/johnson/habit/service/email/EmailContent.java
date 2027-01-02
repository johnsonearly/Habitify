package com.johnson.habit.service.email;

import java.util.List;

/** What an email says, block by block. Nobody writes HTML: EmailRenderer turns this into it, and into plain text. */
public record EmailContent(Look look, List<Block> blocks) {
    public enum Look {
        SQUADUP,
        /** The event's own colours. */
        HUSS
    }

    public enum Type {
        HEADING,
        /** Can hold **bold**, *italic* and [links](https://...). */
        PARAGRAPH,
        /** One item per line. */
        LIST,
        BUTTON,
        IMAGE,
        DIVIDER
    }

    /**
     * @param text  the words; for an image what it shows, which is also what people without images read
     * @param url   where a button leads, or where an image is
     */
    public record Block(Type type, String text, String url) {
        public static Block heading(String text) {
            return new Block(Type.HEADING, text, null);
        }

        public static Block paragraph(String text) {
            return new Block(Type.PARAGRAPH, text, null);
        }

        public static Block list(List<String> items) {
            return new Block(Type.LIST, String.join("\n", items), null);
        }

        public static Block button(String text, String url) {
            return new Block(Type.BUTTON, text, url);
        }

        public static Block image(String text, String url) {
            return new Block(Type.IMAGE, text, url);
        }
    }
}
