package ac.grim.grimac.manager.config.update;

import org.yaml.snakeyaml.nodes.NodeId;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.resolver.Resolver;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ConfigPatcher {

    private final File file;
    private final List<String> lines;
    private final Map<String, NodePosition> locationMap;

    private static final Resolver YAML_RESOLVER = new Resolver();
    private static final Set<String> YAML_KEYWORDS_TO_QUOTE = new HashSet<>(Arrays.asList(
            "y", "Y", "yes", "Yes", "YES", "n", "N", "no", "No", "NO",
            "true", "True", "TRUE", "false", "False", "FALSE",
            "on", "On", "ON", "off", "Off", "OFF",
            "null", "Null", "NULL", "~"
    ));
    private static final String YAML_SPECIAL_CHARS = ":{}[]#|>&*!%@`'\",-?!^$\r\n\t\u0085\u2028\u2029";

    public ConfigPatcher(File configFile) throws IOException {
        this.file = configFile;
        this.lines = Files.readAllLines(configFile.toPath(), StandardCharsets.UTF_8);
        this.locationMap = new HashMap<>();
        mapFile();
    }

    public NodePosition getNodePosition(String path) {
        return locationMap.get(path);
    }

    public void applyChange(PendingChange change) {
        if (change.value() instanceof List) {
            replaceListBlock(change.position(), (List<?>) change.value());
        } else {
            replaceScalarValue(change.position(), change.value());
        }
    }

    /**
     * One pending YAML value-replacement, sortable by descending line index
     * so list-block replacements at low line numbers don't invalidate the
     * cached positions of changes at higher line numbers.
     */
    public record PendingChange(NodePosition position, Object value) implements Comparable<PendingChange> {
        @Override
        public int compareTo(PendingChange other) {
            return Integer.compare(other.position.lineIndex(), this.position.lineIndex());
        }
    }

    private void mapFile() {
        List<String> pathStack = new ArrayList<>();
        List<Integer> indentStack = new ArrayList<>();
        Pattern keyPattern = Pattern.compile("^(\\s*)([^#:]+):(.*)");

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.trim().isEmpty() || line.trim().startsWith("#")) continue;
            Matcher matcher = keyPattern.matcher(line);
            if (matcher.matches()) {
                int currentIndent = matcher.group(1).length();
                String key = matcher.group(2).trim();
                while (!indentStack.isEmpty() && currentIndent <= indentStack.get(indentStack.size() - 1)) {
                    pathStack.remove(pathStack.size() - 1);
                    indentStack.remove(indentStack.size() - 1);
                }
                pathStack.add(key);
                indentStack.add(currentIndent);
                String currentPath = String.join(".", pathStack);
                locationMap.put(currentPath, new NodePosition(i, currentIndent));
            }
        }
    }

    private void replaceScalarValue(NodePosition position, Object value) {
        String line = lines.get(position.lineIndex);
        int afterColon = line.indexOf(':') + 1;
        if (afterColon == 0) return;
        int valueStart = afterColon;
        while (valueStart < line.length() && isSeparationSpace(line.charAt(valueStart))) valueStart++;

        int commentStart = findScalarComment(line, valueStart);
        String comment = "";
        if (commentStart != -1) {
            int separator = commentStart;
            while (separator > valueStart && isSeparationSpace(line.charAt(separator - 1))) separator--;
            comment = (separator == commentStart ? " " : "") + line.substring(separator);
        }

        String prefix = line.substring(0, valueStart) + (valueStart == afterColon ? " " : "");
        lines.set(position.lineIndex, prefix + formatValue(value) + comment);
    }

    private static int findScalarComment(String line, int valueStart) {
        // A hash inside a quoted scalar, or an unseparated hash in plain
        // text such as path#fragment, belongs to the old value.
        char quote = 0;
        for (int i = valueStart; i < line.length(); i++) {
            char current = line.charAt(i);
            if (i == valueStart && (current == '\'' || current == '"')) {
                quote = current;
            } else if (quote == 0) {
                if (current == '#' && (i == valueStart || isSeparationSpace(line.charAt(i - 1)))) return i;
            } else if (quote == '"' && current == '\\') {
                i++;
            } else if (current == quote) {
                if (quote == '\'' && i + 1 < line.length() && line.charAt(i + 1) == quote) {
                    i++; // YAML escapes single quotes by doubling them.
                } else {
                    quote = 0;
                }
            }
        }
        return -1;
    }

    private static boolean isSeparationSpace(char c) {
        return c == ' ' || c == '\t';
    }

    private void replaceListBlock(NodePosition keyPosition, List<?> newList) {
        // If the key has an inline list on its own line (e.g. `chain: [a, b]`),
        // strip the inline value off the line first so it doesn't co-exist with
        // the block-list items we're about to insert below.
        scrubInlineListFromKeyLine(keyPosition.lineIndex);

        int blockStartLine = -1, blockEndLine = keyPosition.lineIndex + 1, listIndent = -1;
        for (int i = keyPosition.lineIndex + 1; i < lines.size(); i++) {
            String line = lines.get(i);
            // Stop the replacement at the last list item, not at the next key:
            // a comment after the final item may document the following setting.
            if (line.trim().isEmpty() || line.trim().startsWith("#")) continue;
            int currentIndent = getIndentation(line);
            if (currentIndent <= keyPosition.indent) break;
            if (line.trim().startsWith("-")) {
                if (blockStartLine == -1) {
                    blockStartLine = i;
                    listIndent = currentIndent;
                }
                blockEndLine = i + 1;
            }
        }
        if (blockStartLine == -1) {
            blockStartLine = keyPosition.lineIndex + 1;
            blockEndLine = blockStartLine;
            listIndent = keyPosition.indent + 2;
        }
        if (blockEndLine > blockStartLine) {
            lines.subList(blockStartLine, blockEndLine).clear();
        }
        if (newList.isEmpty()) {
            // A bare YAML key is null. Keep an explicit empty list before any inline comment.
            String key = lines.get(keyPosition.lineIndex);
            int afterColon = key.indexOf(':') + 1;
            lines.set(keyPosition.lineIndex, key.substring(0, afterColon) + " []" + key.substring(afterColon));
        } else {
            String newBlock = generateListBlock(newList, listIndent);
            lines.addAll(blockStartLine, Arrays.asList(newBlock.split("\r?\n")));
        }
    }

    // ... (generateListBlock, formatValue, getIndentation, save, NodePosition are unchanged from previous correct version) ...
    private String generateListBlock(List<?> list, int indentation) {
        StringBuilder block = new StringBuilder();
        String indentStr = " ".repeat(indentation);
        for (int i = 0; i < list.size(); i++) {
            block.append(indentStr).append("- ").append(formatValue(list.get(i)));
            if (i < list.size() - 1) block.append(System.lineSeparator());
        }
        return block.toString();
    }
    private String formatValue(Object value) {
        if (value == null) return "null";
        if (value instanceof Boolean || value instanceof Number) return value.toString();
        String s = value.toString();
        if (s.isEmpty()) return "\"\"";
        // Match the reader's implicit typing so values such as "0x10" and "1e3"
        // remain strings after a migration rather than becoming numbers.
        boolean needsQuotes = YAML_KEYWORDS_TO_QUOTE.contains(s) || s.startsWith(" ") || s.endsWith(" ")
                || !Tag.STR.equals(YAML_RESOLVER.resolve(NodeId.scalar, s, true));
        if (!needsQuotes) {
            for (char c : YAML_SPECIAL_CHARS.toCharArray()) {
                if (s.indexOf(c) != -1) {
                    needsQuotes = true;
                    break;
                }
            }
        }
        if (needsQuotes) {
            // Keep each patched value on one physical line. YAML otherwise
            // folds line breaks or treats unindented continuations as syntax.
            // Escape the original backslashes before inserting YAML escapes.
            return "\"" + s.replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\r", "\\r")
                    .replace("\n", "\\n")
                    .replace("\t", "\\t")
                    .replace("\u0085", "\\N")
                    .replace("\u2028", "\\L")
                    .replace("\u2029", "\\P") + "\"";
        }
        return s;
    }
    private int getIndentation(String line) {
        for (int i = 0; i < line.length(); i++) if (line.charAt(i) != ' ') return i;
        return 0;
    }

    /**
     * If the key on {@code lineIndex} has an inline list value
     * ({@code key: [a, b, c]}), rewrite the line to {@code key:} so the
     * block-list rewrite below the key doesn't end up doubling the values.
     * Trailing comments are preserved. Lines without an inline-list shape
     * are left untouched.
     */
    private void scrubInlineListFromKeyLine(int lineIndex) {
        String line = lines.get(lineIndex);
        int colonIdx = line.indexOf(':');
        if (colonIdx < 0) return;
        String afterColon = line.substring(colonIdx + 1);
        // Split off any trailing comment so the bracket detection is local
        // to the value portion only.
        int hashIdx = -1;
        boolean inString = false;
        char quote = 0;
        for (int i = 0; i < afterColon.length(); i++) {
            char c = afterColon.charAt(i);
            if (inString) {
                if (c == quote && (i == 0 || afterColon.charAt(i - 1) != '\\')) inString = false;
            } else if (c == '"' || c == '\'') {
                inString = true;
                quote = c;
            } else if (c == '#') {
                hashIdx = i;
                break;
            }
        }
        String valuePart = (hashIdx >= 0 ? afterColon.substring(0, hashIdx) : afterColon).trim();
        String trailingComment = hashIdx >= 0 ? "  " + afterColon.substring(hashIdx).trim() : "";
        if (valuePart.startsWith("[") && valuePart.endsWith("]")) {
            // Inline-list form. Keep "key:" + any trailing comment; let the
            // block-list rewrite happen below.
            lines.set(lineIndex, line.substring(0, colonIdx + 1) + trailingComment);
        }
    }
    public void save() throws IOException {
        Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
    }
    public record NodePosition(int lineIndex, int indent) {}
}
