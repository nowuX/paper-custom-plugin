package dev.customplugin.auth;

import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;

/** Keeps passwords out of the "issued server command" lines that Paper logs. */
public final class PasswordLogFilter extends AbstractFilter {

    private static final Pattern SENSITIVE =
        Pattern.compile("issued server command: /(\\w+:)?(login|l|register|reg)\\b", Pattern.CASE_INSENSITIVE);

    static boolean isSensitive(String message) {
        return SENSITIVE.matcher(message).find();
    }

    @Override
    public Result filter(LogEvent event) {
        return isSensitive(event.getMessage().getFormattedMessage()) ? Result.DENY : Result.NEUTRAL;
    }

    public void install() {
        start();
        ((Logger) LogManager.getRootLogger()).get().addFilter(this);
    }

    public void uninstall() {
        ((Logger) LogManager.getRootLogger()).get().removeFilter(this);
        stop();
    }
}
