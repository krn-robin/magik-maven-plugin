package com.keronic.majestik.maven.deps;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * A small XML scanner that records element nesting and character offsets into the original text, so that
 * edits can be made on the text itself. Comments, processing instructions, the XML declaration and DOCTYPE
 * are skipped; CDATA content counts as character data. Attribute values are skipped, not parsed.
 */
final class PomScanner {

    /** An element. Offsets index the scanned text. */
    static final class Element {
        final String name;
        /** Offset of the '&lt;' that opens the start tag. */
        final int start;
        /** Offset just after the start tag's '&gt;' (for self-closing tags, just after '/&gt;'). */
        int contentStart;
        /** Offset of the '&lt;/' of the end tag (equal to {@link #end} for self-closing tags). */
        int closeStart;
        /** Offset just after the element's last '&gt;'. */
        int end;
        boolean selfClosing;
        final List<Element> children = new ArrayList<>();
        /** Direct character data, with comments excluded. */
        final StringBuilder text = new StringBuilder();

        Element(String name, int start) {
            this.name = name;
            this.start = start;
        }
    }

    private PomScanner() {
    }

    /** Returns a synthetic document element whose children are the top-level elements. */
    static Element parse(String s) {
        Element document = new Element("#document", 0);
        Deque<Element> stack = new ArrayDeque<>();
        stack.push(document);
        int n = s.length();
        int pos = 0;
        while (pos < n) {
            if (s.charAt(pos) != '<') {
                int next = s.indexOf('<', pos);
                next = next < 0 ? n : next;
                stack.peek().text.append(s, pos, next);
                pos = next;
            } else if (s.startsWith("<!--", pos)) {
                pos = after(s, "-->", pos + 4, pos, "unterminated comment");
            } else if (s.startsWith("<![CDATA[", pos)) {
                int end = s.indexOf("]]>", pos + 9);
                if (end < 0) {
                    throw error("unterminated CDATA section", pos);
                }
                stack.peek().text.append(s, pos + 9, end);
                pos = end + 3;
            } else if (s.startsWith("<?", pos)) {
                pos = after(s, "?>", pos + 2, pos, "unterminated processing instruction");
            } else if (s.startsWith("<!", pos)) {
                pos = skipDeclaration(s, pos);
            } else if (s.startsWith("</", pos)) {
                int gt = s.indexOf('>', pos);
                if (gt < 0) {
                    throw error("unterminated end tag", pos);
                }
                String name = s.substring(pos + 2, gt).strip();
                Element top = stack.peek();
                if (top == document || !top.name.equals(name)) {
                    throw error("unexpected end tag </" + name + ">", pos);
                }
                stack.pop();
                top.closeStart = pos;
                top.end = gt + 1;
                pos = gt + 1;
            } else {
                int nameEnd = pos + 1;
                while (nameEnd < n && !isNameEnd(s.charAt(nameEnd))) {
                    nameEnd++;
                }
                String name = s.substring(pos + 1, nameEnd);
                if (name.isEmpty()) {
                    throw error("empty tag name", pos);
                }
                int gt = tagEnd(s, nameEnd, pos);
                Element element = new Element(name, pos);
                element.contentStart = gt + 1;
                stack.peek().children.add(element);
                if (s.charAt(gt - 1) == '/') {
                    element.selfClosing = true;
                    element.closeStart = gt + 1;
                    element.end = gt + 1;
                } else {
                    stack.push(element);
                }
                pos = gt + 1;
            }
        }
        if (stack.size() != 1) {
            throw error("unclosed element <" + stack.peek().name + ">", n);
        }
        return document;
    }

    private static boolean isNameEnd(char c) {
        return Character.isWhitespace(c) || c == '/' || c == '>';
    }

    /** Index of the '&gt;' that closes a start tag, skipping quoted attribute values. */
    private static int tagEnd(String s, int from, int tagStart) {
        char quote = 0;
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '>') {
                return i;
            }
        }
        throw error("unterminated start tag", tagStart);
    }

    private static int after(String s, String terminator, int from, int at, String problem) {
        int idx = s.indexOf(terminator, from);
        if (idx < 0) {
            throw error(problem, at);
        }
        return idx + terminator.length();
    }

    /** Skips a markup declaration such as DOCTYPE, including an internal subset in brackets. */
    private static int skipDeclaration(String s, int pos) {
        int depth = 0;
        char quote = 0;
        for (int i = pos + 2; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
            } else if (c == '>' && depth <= 0) {
                return i + 1;
            }
        }
        throw error("unterminated declaration", pos);
    }

    private static IllegalArgumentException error(String problem, int offset) {
        return new IllegalArgumentException("pom.xml: " + problem + " at offset " + offset);
    }
}
