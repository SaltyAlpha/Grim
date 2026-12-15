package ac.grim.grimac.utils.common;

import org.incendo.cloud.suggestion.Suggestion;

import java.util.regex.Pattern;

/** Quotes a single history target for Brigadier without changing the lookup value. */
public final class BrigadierArgumentUtil {
    // Brigadier's StringReader.isAllowedInUnquotedString accepts only this ASCII subset.
    private static final Pattern WORD = Pattern.compile("[a-zA-Z0-9_.+-]+");

    private BrigadierArgumentUtil() {
    }

    /** Strip one opening quote before looking up an incomplete name. */
    public static String stripOpeningQuote(String value) {
        return value.startsWith("\"") || value.startsWith("'") ? value.substring(1) : value;
    }

    public static String quoteIfNeeded(String value) {
        if (WORD.matcher(value).matches()) return value;
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    public static Suggestion quoteSuggestion(Suggestion suggestion) {
        String value = suggestion.suggestion();
        String quoted = quoteIfNeeded(value);
        return value.equals(quoted) ? suggestion : suggestion.withSuggestion(quoted);
    }
}
